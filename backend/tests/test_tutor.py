from sqlalchemy import func, select

from app import ai
from app.db import SessionLocal
from app.models import Conversation

from .conftest import ask, login


def _send(client, h, conv, **body):
    return client.post(f"/chats/{conv}/messages", json=body, headers=h)


def test_create_modes_and_shape(client, outbox):
    h = login(client, outbox)
    c = client.post("/chats", json={"topic_id": "basis-data"}, headers=h).json()
    assert c["mode"] == "normal" and c["hint_level"] == 0
    t = client.post("/chats", json={"topic_id": "basis-data", "mode": "tutor"}, headers=h).json()
    assert t["mode"] == "tutor" and t["message_count"] == 0
    assert client.post("/chats", json={"topic_id": "basis-data", "mode": "socrates"}, headers=h).status_code == 422


def test_seeded_chat_answers_first_message(client, outbox, ai_reply):
    h = login(client, outbox)
    seed = "Tentukan bentuk 2NF dari tabel berikut:\nNIM | Nama | KodeMK"
    r = client.post("/chats", json={"topic_id": "basis-data", "mode": "tutor", "seed": seed}, headers=h)
    assert r.status_code == 200
    conv = r.json()
    assert conv["message_count"] == 2 and conv["title"].startswith("Tentukan bentuk 2NF")
    assert ai_reply[-1][2] is True and ai_reply[-1][1] == [{"role": "user", "content": seed}]
    msgs = client.get(f"/chats/{conv['id']}", headers=h).json()["messages"]
    assert [m["role"] for m in msgs] == ["user", "assistant"] and msgs[0]["content"] == seed
    assert client.post("/chats", json={"topic_id": "basis-data", "seed": "x" * 2001}, headers=h).status_code == 422


def test_seed_failure_stores_nothing(client, outbox, monkeypatch):
    def boom(*a, **kw):
        raise ai.AIError

    monkeypatch.setattr(ai, "chat_reply", boom)
    h = login(client, outbox)
    r = client.post("/chats", json={"topic_id": "basis-data", "seed": "Soal"}, headers=h)
    assert r.status_code == 502
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(Conversation)) == 0


def test_hint_ladder_and_reveal(client, outbox, ai_reply):
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "pemrograman", "mode": "tutor"}, headers=h).json()["id"]
    r = _send(client, h, conv, intent="hint")
    assert r.status_code == 400 and "soal" in r.json()["detail"]

    _, first = ask(client, h, conv, content="Berapa hasil fib(5)?")
    assert first["hint_level"] == 0 and first["reward"]["xp_awarded"] == 2
    assert ai_reply[-1][2] is True

    r1 = _send(client, h, conv, intent="hint").json()
    assert r1["hint_level"] == 1 and r1["user_message"]["content"] == "Minta petunjuk"
    assert r1["reward"]["xp_awarded"] == 0
    assert "petunjuk kecil" in ai_reply[-1][1][-1]["content"]
    assert _send(client, h, conv, intent="hint").json()["hint_level"] == 2
    r = _send(client, h, conv, intent="hint")
    assert r.status_code == 400 and "Tunjukkan jawaban" in r.json()["detail"]

    rv = _send(client, h, conv, intent="reveal").json()
    assert rv["hint_level"] == 0 and rv["user_message"]["content"] == "Tunjukkan jawaban"
    assert "jawaban lengkap" in ai_reply[-1][1][-1]["content"]

    # A typed attempt starts a fresh hint budget.
    _send(client, h, conv, intent="hint")
    assert ask(client, h, conv, content="Apakah 5?")[1]["hint_level"] == 0
    detail = client.get(f"/chats/{conv}", headers=h).json()["conversation"]
    assert detail["hint_level"] == 0 and detail["title"] == "Berapa hasil fib(5)?"


def test_intent_rules(client, outbox, ai_reply):
    h = login(client, outbox)
    conv, _ = ask(client, h)
    r = _send(client, h, conv, intent="hint")
    assert r.status_code == 400 and "Mode Tutor" in r.json()["detail"]
    assert _send(client, h, conv, intent="nudge").status_code == 422
    assert _send(client, h, conv, intent="hint", mode="simpler").status_code == 400


def test_patch_mode(client, outbox, ai_reply):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    conv, _ = ask(client, a)
    r = client.patch(f"/chats/{conv}", json={"mode": "tutor"}, headers=a)
    assert r.status_code == 200 and r.json()["mode"] == "tutor"
    _send(client, a, conv, intent="hint")
    assert client.get(f"/chats/{conv}", headers=a).json()["conversation"]["hint_level"] == 1
    assert client.patch(f"/chats/{conv}", json={"mode": "normal"}, headers=a).json()["hint_level"] == 0
    assert client.patch(f"/chats/{conv}", json={"mode": "tutor"}, headers=b).status_code == 404
    assert client.patch(f"/chats/{conv}", json={"mode": "loud"}, headers=a).status_code == 422
    ask(client, a, conv, content="Normal lagi")
    assert ai_reply[-1][2] is False
