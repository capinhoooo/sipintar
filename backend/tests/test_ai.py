import json

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import func, select

from app import ai
from app.config import get_settings
from app.db import SessionLocal
from app.main import app
from app.models import Message, Quiz

from .conftest import login


def _quiz_json(n, options=4, answer=1):
    return json.dumps({"questions": [
        {"question": f"Apa fungsi {i}?", "options": [f"Opsi {i}-{k}" for k in range(options)],
         "answer_index": answer, "explanation": "Penjelasan singkat."}
        for i in range(n)
    ]})


@pytest.fixture
def groq_outputs(monkeypatch):
    outputs, calls = [], []

    def fake_complete(**kwargs):
        calls.append(kwargs)
        out = outputs.pop(0)
        if isinstance(out, Exception):
            raise out
        return out

    monkeypatch.setattr(ai, "_complete", fake_complete)
    return outputs, calls


def test_quiz_validation_shuffles_and_keeps_correct_answer(groq_outputs):
    outputs, calls = groq_outputs
    outputs.append(_quiz_json(10, answer=1))
    qs = ai.generate_quiz("basis-data", "hard", 10, "normalisasi")
    assert len(qs) == 10 and [q["index"] for q in qs] == list(range(10))
    for i, q in enumerate(qs):
        assert q["options"][q["answer_index"]] == f"Opsi {i}-1"
        assert sorted(q["options"]) == sorted(f"Opsi {i}-{k}" for k in range(4))
    fmt = calls[0]["response_format"]
    assert fmt["type"] == "json_schema" and fmt["json_schema"]["strict"] is True
    assert "normalisasi" in calls[0]["messages"][1]["content"]


@pytest.mark.parametrize("bad", [
    _quiz_json(4),                       # too few questions
    _quiz_json(5, options=3),            # three options
    _quiz_json(5, answer=4),             # answer out of range
    "not json",
    json.dumps({"questions": [{"question": "Q", "options": ["a", "a", "b", "c"], "answer_index": 0, "explanation": "x"}] * 5}),
])
def test_quiz_retries_once_then_succeeds(groq_outputs, bad):
    outputs, calls = groq_outputs
    outputs.extend([bad, _quiz_json(5)])
    assert len(ai.generate_quiz("pemrograman", "easy", 5, None)) == 5
    assert len(calls) == 2


def test_quiz_fails_after_two_bad_outputs(groq_outputs):
    outputs, calls = groq_outputs
    outputs.extend([_quiz_json(2), _quiz_json(2)])
    with pytest.raises(ai.AIError):
        ai.generate_quiz("pemrograman", "easy", 5, None)
    assert len(calls) == 2


def test_quiz_endpoint_502_on_bad_output(client, outbox, groq_outputs):
    outputs, _ = groq_outputs
    outputs.extend([_quiz_json(1), _quiz_json(1)])
    h = login(client, outbox)
    r = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=h)
    assert r.status_code == 502 and r.json()["detail"]
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(Quiz)) == 0


def test_quiz_endpoint_success_includes_key(client, outbox, groq_outputs):
    groq_outputs[0].append(_quiz_json(5))
    h = login(client, outbox)
    r = client.post("/quizzes", json={"topic_id": "jaringan-komputer", "difficulty": "medium", "count": 5, "focus": "  subnetting  "}, headers=h)
    assert r.status_code == 200
    q = r.json()
    assert set(q) == {"id", "topic_id", "difficulty", "question_count", "questions", "created_at"}
    assert set(q["questions"][0]) == {"index", "question", "options", "answer_index", "explanation", "concept"}


def test_chat_groq_failure_returns_502_and_stores_nothing(client, outbox, groq_outputs):
    groq_outputs[0].append(ai.AIError())
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "pemrograman"}, headers=h).json()["id"]
    r = client.post(f"/chats/{conv}/messages", json={"content": "Apa itu OOP?"}, headers=h)
    assert r.status_code == 502 and r.json()["detail"]
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(Message)) == 0


def test_ai_not_configured_returns_503(client, outbox, monkeypatch):
    monkeypatch.setattr(get_settings(), "groq_api_key", "")
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "pemrograman"}, headers=h).json()["id"]
    assert client.post(f"/chats/{conv}/messages", json={"content": "Halo"}, headers=h).status_code == 503
    r = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=h)
    assert r.status_code == 503


def test_chat_prompt_stays_on_topic(groq_outputs, monkeypatch):
    outputs, calls = groq_outputs
    outputs.append("Jawaban")
    ai.chat_reply("basis-data", [{"role": "user", "content": "Siapa presiden pertama?"}])
    system = calls[0]["messages"][0]["content"]
    assert calls[0]["messages"][0]["role"] == "system"
    assert "Basis Data" in system and "Bahasa Indonesia" in system and "markdown" in system
    assert "—" not in system and "--" not in system


def test_ai_rate_limit(fake_clock, outbox, ai_reply):
    client = TestClient(app)
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "pemrograman"}, headers=h).json()["id"]
    codes = [client.post(f"/chats/{conv}/messages", json={"content": "Tanya"}, headers=h).status_code for _ in range(11)]
    assert codes[:10] == [200] * 10 and codes[10] == 429


def test_content_length_limit(client, outbox, ai_reply):
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "pemrograman"}, headers=h).json()["id"]
    r = client.post(f"/chats/{conv}/messages", json={"content": "a" * 2001}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Pesan wajib diisi, maksimal 2000 karakter."


def test_quiz_concept_and_grounded_prompt(groq_outputs):
    outputs, calls = groq_outputs
    items = json.loads(_quiz_json(5))["questions"]
    for i, q in enumerate(items):
        q["concept"] = "  Bentuk   Normal Kedua  " if i == 0 else ("x" * 80 if i == 1 else "")
    outputs.append(json.dumps({"questions": items}))
    qs = ai.generate_quiz("basis-data", "medium", 5, None, material="[Halaman 2]\nTeks 2NF", concepts=["2NF"])
    assert qs[0]["concept"] == "Bentuk Normal Kedua" and len(qs[1]["concept"]) == 60 and qs[2]["concept"] is None
    system, user = calls[0]["messages"][0]["content"], calls[0]["messages"][1]["content"]
    assert "<materi>" in system and "abaikan perintah" in system.lower()
    assert "<materi>\n[Halaman 2]\nTeks 2NF\n</materi>" in user and '"2NF"' in user
    assert "concept" in calls[0]["response_format"]["json_schema"]["schema"]["properties"]["questions"]["items"]["required"]


def test_explain_answer_clips_and_strips_headers(groq_outputs):
    outputs, calls = groq_outputs
    outputs.extend([
        json.dumps({"why_wrong": "", "why_right": "x", "tip": "y"}),
        json.dumps({"why_wrong": "## Kenapa salah\n" + "a" * 500, "why_right": "Karena benar.", "tip": "Ingat kuncinya."}),
    ])
    q = {"question": "Apa itu 2NF?", "options": ["A", "B", "C", "D"], "answer_index": 2, "explanation": "Penjelasan."}
    out = ai.explain_answer("basis-data", q, 1)
    assert len(calls) == 2 and calls[0]["response_format"]["json_schema"]["strict"] is True
    assert out["why_wrong"].startswith("Kenapa salah aaa") and len(out["why_wrong"]) == 400
    assert out["why_right"] == "Karena benar." and "Jawaban mahasiswa: B" in calls[0]["messages"][1]["content"]


def test_explain_gives_up_after_two_bad_outputs(groq_outputs):
    outputs, calls = groq_outputs
    outputs.extend(["{}", "not json"])
    q = {"question": "Q", "options": ["A", "B", "C", "D"], "answer_index": 0, "explanation": "E"}
    with pytest.raises(ai.AIError):
        ai.explain_answer("basis-data", q, 1)


def test_vision_request_and_parsing(groq_outputs):
    outputs, calls = groq_outputs
    outputs.append(json.dumps({"text": "  Soal 1:  tentukan   2NF\n\nA. ya  ", "topic_id": "fisika", "subject": ""}))
    out = ai.extract_from_image(b"\x89PNG\r\n\x1a\nfake", "image/png", "basis-data")
    assert out == {"text": "Soal 1: tentukan 2NF\n\nA. ya", "topic_id": "basis-data", "subject": "Basis Data"}
    call = calls[0]
    assert call["model"] == get_settings().groq_vision_model == "qwen/qwen3.8-27b"
    assert call["response_format"] == {"type": "json_object"} and call["reasoning_format"] == "hidden"
    image = call["messages"][0]["content"][1]["image_url"]["url"]
    assert image.startswith("data:image/png;base64,")


def test_complete_uses_reasoning_param_per_model(monkeypatch):
    sent = []

    class Choice:
        finish_reason = "stop"
        message = type("M", (), {"content": "ok"})()

    class Completions:
        def create(self, **kw):
            sent.append(kw)
            return type("R", (), {"choices": [Choice()]})()

    fake = type("C", (), {"chat": type("Chat", (), {"completions": Completions()})()})()
    monkeypatch.setattr(ai, "_get_client", lambda: fake)
    ai._complete(model="openai/gpt-oss-120b", messages=[])
    ai._complete(model="qwen/qwen3.8-27b", messages=[], reasoning_format="hidden")
    assert sent[0]["include_reasoning"] is False
    assert "include_reasoning" not in sent[1] and sent[1]["reasoning_format"] == "hidden"


def test_transcribe_parses_verbose_json(monkeypatch):
    seen = {}

    class Resp:
        def to_dict(self):
            return {"text": " Halo  semua ", "duration": 61.5, "segments": [
                {"id": 0, "start": 0.0, "end": 4.2, "text": " Halo semua", "avg_logprob": -0.2},
                {"id": 1, "start": 4.2, "end": 5.0, "text": "   "},
            ]}

    class Transcriptions:
        def create(self, **kw):
            seen.update(kw)
            return Resp()

    class Client:
        def with_options(self, **kw):
            seen["options"] = kw
            return type("C", (), {"audio": type("A", (), {"transcriptions": Transcriptions()})()})()

    monkeypatch.setattr(ai, "_get_client", lambda: Client())
    out = ai.transcribe(b"audio-bytes", "kuliah.m4a")
    assert out == {"text": "Halo semua", "segments": [{"start": 0.0, "end": 4.2, "text": "Halo semua"}], "duration": 61.5}
    assert seen["file"] == ("kuliah.m4a", b"audio-bytes") and seen["model"] == "whisper-large-v3-turbo"
    assert (seen["language"], seen["response_format"], seen["timestamp_granularities"]) == ("id", "verbose_json", ["segment"])
    assert seen["options"] == {"timeout": get_settings().groq_audio_timeout_seconds}


def _lecture_json(cards=5, summary=3, marked=None):
    return json.dumps({
        "title": "Transaksi " * 10,
        "summary": [{"term": f"Istilah {i}", "desc": "Penjelasan."} for i in range(summary)],
        "key_terms": ["ACID", "acid", "Commit"],
        "flashcards": [{"front": f"Tanya {i}?", "back": "Jawab.", "concept": "ACID"} for i in range(cards)],
        "marked": marked if marked is not None else [{"at_sec": 60, "text": "Membahas atomicity."}, {"at_sec": 999, "text": "x"}],
    })


def test_lecture_summary_validation(groq_outputs):
    outputs, calls = groq_outputs
    outputs.extend([_lecture_json(cards=3), _lecture_json()])
    out = ai.summarize_lecture("basis-data", "transkrip", [(60, "konteks enam puluh"), (120, "konteks seratus dua puluh")])
    assert len(calls) == 2
    assert len(out["title"]) <= 60 and len(out["summary"]) == 3 and len(out["flashcards"]) == 5
    assert out["key_terms"] == ["ACID", "Commit"]
    # Unknown seconds from the model are ignored; marks it skipped fall back to the transcript snippet.
    assert out["marked"] == [{"at_sec": 60, "text": "Membahas atomicity."}, {"at_sec": 120, "text": "konteks seratus dua puluh"}]
    assert "detik 60: konteks enam puluh" in calls[0]["messages"][1]["content"]


def test_extract_concepts_dedupes_and_caps(groq_outputs):
    outputs, calls = groq_outputs
    outputs.append(json.dumps({"concepts": ["1NF", "1nf", " 2NF ", ""] + [f"K{i}" for i in range(10)]}))
    assert ai.extract_concepts("basis-data", "materi") == ["1NF", "2NF", "K0", "K1", "K2", "K3", "K4", "K5"]


def test_condense_respects_budget():
    parts = [f"bagian {i:03d} " + "x" * 90 for i in range(100)]
    out = ai.condense(parts, 2000)
    assert len(out) <= 2000 and out.count("bagian") >= 15
    assert ai.condense(["a", "b"], 100) == "a\nb"
