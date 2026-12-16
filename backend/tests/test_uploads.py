import json

import pytest
from sqlalchemy import func, select
from starlette.formparsers import MultiPartParser

from app import ai
from app.db import SessionLocal
from app.maintenance import purge_expired_sources
from app.models import StudySource
from app.uploads import AUDIO_MAX

from .conftest import login, make_pdf

PNG = b"\x89PNG\r\n\x1a\n" + b"\x00" * 64
JPEG = b"\xff\xd8\xff\xe0" + b"\x00" * 64
WEBP = b"RIFF\x00\x00\x00\x00WEBPVP8 " + b"\x00" * 64
GIF = b"GIF89a" + b"\x00" * 64
M4A = b"\x00\x00\x00\x20ftypM4A \x00\x00\x00\x00M4A mp42isom" + b"\x00" * 256


@pytest.fixture
def vision(monkeypatch):
    calls = []

    def fake(data, mime, hint):
        calls.append((len(data), mime, hint))
        return {"text": "Tentukan 2NF dari tabel R(A, B, C).", "topic_id": "basis-data", "subject": "Normalisasi"}

    monkeypatch.setattr(ai, "extract_from_image", fake)
    return calls


def _photo(client, h, data, topic="pemrograman", name="soal.jpg"):
    return client.post("/vision/extract", files={"image": (name, data, "image/jpeg")}, data={"topic_id": topic}, headers=h)


def test_uploads_stay_in_memory():
    assert MultiPartParser.spool_max_size >= AUDIO_MAX


def test_vision_extract(client, outbox, vision):
    h = login(client, outbox)
    r = _photo(client, h, PNG)
    assert r.status_code == 200
    assert r.json() == {"text": "Tentukan 2NF dari tabel R(A, B, C).", "topic_id": "basis-data", "subject": "Normalisasi"}
    # MIME comes from magic bytes, not the declared content type.
    assert vision[-1][1:] == ("image/png", "pemrograman")
    assert _photo(client, h, JPEG).status_code == 200 and vision[-1][1] == "image/jpeg"
    assert _photo(client, h, WEBP).status_code == 200 and vision[-1][1] == "image/webp"


def test_vision_validation(client, outbox, vision, monkeypatch):
    h = login(client, outbox)
    r = _photo(client, h, GIF)
    assert r.status_code == 415 and r.json()["detail"] == "Foto harus berformat JPEG, PNG, atau WebP."
    r = _photo(client, h, JPEG + b"\x00" * (4 * 1024 * 1024))
    assert r.status_code == 413 and r.json()["detail"]
    assert _photo(client, h, PNG, topic="fisika").status_code == 422
    r = client.post("/vision/extract", data={"topic_id": "pemrograman"}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Foto wajib dikirim (JPEG, PNG, atau WebP)."
    assert client.post("/vision/extract", files={"image": ("a.jpg", PNG)}, data={"topic_id": "pemrograman"}).status_code == 401
    assert vision == []

    monkeypatch.setattr(ai, "extract_from_image", lambda *a: {"text": "", "topic_id": "pemrograman", "subject": "x"})
    r = _photo(client, h, PNG)
    assert r.status_code == 422 and "foto ulang" in r.json()["detail"]


def test_json_body_limit(client, outbox):
    h = login(client, outbox)
    r = client.post("/chats", content=b'{"topic_id": "' + b"a" * (1024 * 1024) + b'"}', headers={**h, "content-type": "application/json"})
    assert r.status_code == 413 and r.json() == {"detail": "Data yang dikirim terlalu besar."}


@pytest.fixture
def concepts(monkeypatch):
    calls = []

    def fake(topic_id, material):
        calls.append(material)
        return ["1NF", "2NF", "3NF"]

    monkeypatch.setattr(ai, "extract_concepts", fake)
    return calls


def _pdf(client, h, data, name="Catatan Basis Data.pdf", topic="basis-data"):
    return client.post("/sources/pdf", files={"file": (name, data, "application/pdf")}, data={"topic_id": topic}, headers=h)


def test_pdf_upload_and_quiz_from_pages(client, outbox, concepts, ai_quiz, fake_clock):
    h = login(client, outbox)
    r = _pdf(client, h, make_pdf(["Normalisasi 1NF", "Bentuk 2NF dan dependensi parsial", "Bentuk 3NF"]), name="../../etc/Bab 3.pdf")
    assert r.status_code == 200
    src = r.json()
    assert set(src) == {"id", "filename", "pages", "concepts", "expires_at"}
    assert (src["filename"], src["pages"], src["concepts"]) == ("Bab 3.pdf", 3, ["1NF", "2NF", "3NF"])
    assert src["expires_at"] == "2026-11-19T05:00:00Z"
    assert "[Halaman 2]" in concepts[0] and "dependensi parsial" in concepts[0]

    body = {"topic_id": "basis-data", "difficulty": "medium", "count": 5,
            "source": {"type": "pdf", "id": src["id"], "page_from": 2, "page_to": 3, "concepts": ["2NF"]}}
    r = client.post("/quizzes", json=body, headers=h)
    assert r.status_code == 200 and r.json()["questions"][0]["concept"] == "Rekursi"
    assert "[Halaman 2]" in ai_quiz[-1]["material"] and "Normalisasi 1NF" not in ai_quiz[-1]["material"]
    assert ai_quiz[-1]["concepts"] == ["2NF"]

    r = client.post("/quizzes", json={**body, "source": {**body["source"], "page_to": 9}}, headers=h)
    assert r.status_code == 422 and "3 halaman" in r.json()["detail"]
    r = client.post("/quizzes", json={**body, "source": {**body["source"], "page_from": 3, "page_to": 2}}, headers=h)
    assert r.status_code == 422
    other = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    assert client.post("/quizzes", json=body, headers=other).status_code == 404

    fake_clock.set("2026-11-19T05:00:01Z")
    r = client.post("/quizzes", json=body, headers=h)
    assert r.status_code == 404 and "24 jam" in r.json()["detail"]
    assert purge_expired_sources(fake_clock.value) == 1
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(StudySource)) == 0


def test_pdf_rejections(client, outbox, concepts):
    h = login(client, outbox)
    r = _pdf(client, h, b"hello, not a pdf")
    assert r.status_code == 415 and r.json()["detail"] == "File harus berupa PDF."
    r = _pdf(client, h, make_pdf(["x"] * 61))
    assert r.status_code == 422 and "60 halaman" in r.json()["detail"]
    r = _pdf(client, h, make_pdf(["", ""]))
    assert r.status_code == 422 and "scan" in r.json()["detail"]
    r = _pdf(client, h, b"%PDF-1.4\ngarbage that is not a pdf body")
    assert r.status_code == 422 and r.json()["detail"] == "File PDF rusak atau tidak bisa dibaca."
    r = _pdf(client, h, b"%PDF-1.4\n" + b"0" * (10 * 1024 * 1024))
    assert r.status_code == 413
    assert concepts == []


def test_quiz_from_photo_text(client, outbox, ai_quiz):
    h = login(client, outbox)
    body = {"topic_id": "basis-data", "difficulty": "easy", "count": 5, "source": {"type": "text", "text": "  Soal tentang 2NF  "}}
    assert client.post("/quizzes", json=body, headers=h).status_code == 200
    assert ai_quiz[-1]["material"] == "Soal tentang 2NF"
    r = client.post("/quizzes", json={**body, "source": {"type": "text", "text": "x" * 4001}}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Teks materi wajib diisi, maksimal 4000 karakter."
    assert client.post("/quizzes", json={**body, "source": {"type": "video", "id": "x"}}, headers=h).status_code == 422


@pytest.fixture
def lecture_ai(monkeypatch):
    calls = {}

    def fake_transcribe(data, filename):
        calls["bytes"] = len(data)
        return {
            "text": "Hari ini kita bahas transaksi. Atomicity berarti semua atau tidak sama sekali. Isolation mencegah gangguan.",
            "segments": [
                {"start": 0.0, "end": 60.0, "text": "Hari ini kita bahas transaksi."},
                {"start": 1100.0, "end": 1130.0, "text": "Atomicity berarti semua atau tidak sama sekali."},
                {"start": 2000.0, "end": 2030.0, "text": "Isolation mencegah gangguan."},
            ],
            "duration": 2400.4,
        }

    def fake_summary(topic_id, excerpt, moments):
        calls["moments"] = moments
        calls["excerpt"] = excerpt
        return {
            "title": "Transaksi dan ACID",
            "summary": [{"term": t, "desc": f"Penjelasan {t}."} for t in ("Atomicity", "Consistency", "Isolation")],
            "key_terms": ["ACID", "Commit"],
            "flashcards": [{"front": f"Apa itu konsep {i}?", "back": f"Jawaban {i}.", "concept": "ACID"} for i in range(5)],
            "marked": [{"at_sec": sec, "text": "Penjelasan atomicity."} for sec, _ in moments],
        }

    monkeypatch.setattr(ai, "transcribe", fake_transcribe)
    monkeypatch.setattr(ai, "summarize_lecture", fake_summary)
    return calls


def _lecture(client, h, audio=M4A, marks="[1120, 99999]", duration="2400", topic="basis-data"):
    return client.post(
        "/lectures", files={"audio": ("rekaman.m4a", audio, "audio/mp4")},
        data={"topic_id": topic, "marks": marks, "duration_sec": duration}, headers=h,
    )


def test_lecture_create_list_detail_save_delete(client, outbox, lecture_ai, ai_quiz):
    h = login(client, outbox)
    r = _lecture(client, h)
    assert r.status_code == 200
    lec = r.json()
    assert set(lec) == {"id", "topic_id", "title", "duration_sec", "summary", "key_terms", "marked", "flashcards", "saved_to_review", "created_at"}
    assert (lec["title"], lec["duration_sec"], lec["flashcards"], lec["saved_to_review"]) == ("Transaksi dan ACID", 2400, 5, False)
    assert lec["marked"] == [{"at_sec": 1120, "text": "Penjelasan atomicity."}]
    # Marks beyond the duration are dropped; the bookmark context comes from the nearby segment.
    assert [m for m, _ in lecture_ai["moments"]] == [1120] and "Atomicity" in lecture_ai["moments"][0][1]
    assert lecture_ai["bytes"] == len(M4A)

    r = client.post("/review/cards", json={"source": "lecture", "source_ref": lec["id"]}, headers=h)
    assert r.json() == {"added": 5}
    assert client.post("/review/cards", json={"source": "lecture", "source_ref": lec["id"]}, headers=h).json() == {"added": 0}
    assert client.get("/review/summary", headers=h).json()["due_today"] == 5

    listed = client.get("/lectures", headers=h).json()
    assert [l["id"] for l in listed] == [lec["id"]] and listed[0]["saved_to_review"] is True
    detail = client.get(f"/lectures/{lec['id']}", headers=h).json()
    assert detail["transcript"].startswith("Hari ini") and len(detail["flashcard_items"]) == 5
    assert set(detail["flashcard_items"][0]) == {"front", "back", "concept"}

    body = {"topic_id": "basis-data", "difficulty": "medium", "count": 10, "source": {"type": "lecture", "id": lec["id"]}}
    assert client.post("/quizzes", json=body, headers=h).status_code == 200
    assert "Atomicity" in ai_quiz[-1]["material"]

    other = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    assert client.get(f"/lectures/{lec['id']}", headers=other).status_code == 404
    assert client.delete(f"/lectures/{lec['id']}", headers=other).status_code == 404
    assert client.post("/review/cards", json={"source": "lecture", "source_ref": lec["id"]}, headers=other).status_code == 404
    assert client.post("/quizzes", json=body, headers=other).status_code == 404
    assert client.get("/lectures", headers=other).json() == []

    assert client.delete(f"/lectures/{lec['id']}", headers=h).status_code == 204
    assert client.get(f"/lectures/{lec['id']}", headers=h).status_code == 404


def test_lecture_validation(client, outbox, lecture_ai, monkeypatch):
    h = login(client, outbox)
    r = _lecture(client, h, audio=b"ID3" + b"\x00" * 100)
    assert r.status_code == 415 and "M4A" in r.json()["detail"]
    for marks in ("not json", '{"a": 1}', "[1.5]", "[-1]", json.dumps(list(range(101)))):
        r = _lecture(client, h, marks=marks)
        assert r.status_code == 422 and r.json()["detail"].startswith("Penanda"), marks
    r = _lecture(client, h, duration="5401")
    assert r.status_code == 422 and r.json()["detail"] == "Durasi rekaman harus 1 sampai 5400 detik."
    r = client.post("/lectures", data={"topic_id": "basis-data", "duration_sec": "60"}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Rekaman wajib dikirim."
    assert "bytes" not in lecture_ai

    monkeypatch.setattr(ai, "transcribe", lambda data, name: {"text": "", "segments": [], "duration": 3.0})
    r = _lecture(client, h, marks="[]")
    assert r.status_code == 422 and "suara" in r.json()["detail"]

    def boom(*a):
        raise ai.AIError

    monkeypatch.setattr(ai, "transcribe", boom)
    assert _lecture(client, h).status_code == 502


def test_chunked_upload_over_route_limit_is_json(client, outbox, vision):
    h = login(client, outbox)
    boundary = "sipintarboundary"
    payload = (
        f"--{boundary}\r\nContent-Disposition: form-data; name=\"topic_id\"\r\n\r\npemrograman\r\n"
        f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"a.jpg\"\r\n"
        "Content-Type: image/jpeg\r\n\r\n"
    ).encode() + JPEG + b"\x00" * (5 * 1024 * 1024) + f"\r\n--{boundary}--\r\n".encode()

    def chunks():
        for i in range(0, len(payload), 64 * 1024):
            yield payload[i:i + 64 * 1024]

    # A generator body is sent without Content-Length, so only the route limiter can stop it.
    r = client.post("/vision/extract", content=chunks(), headers={**h, "content-type": f"multipart/form-data; boundary={boundary}"})
    assert r.status_code == 413 and r.json() == {"detail": "Data yang dikirim terlalu besar."}
    assert vision == []
