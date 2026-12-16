import os
import re
from datetime import UTC, datetime, timedelta

# Optional real MySQL run: TEST_DATABASE_URL=mysql+pymysql://.../sipintar_test pytest
TEST_DB = os.environ.get("TEST_DATABASE_URL", "sqlite://")
# Every test drops all tables, so refuse anything that does not look like a throwaway database.
assert TEST_DB == "sqlite://" or TEST_DB.split("?")[0].endswith("_test"), "TEST_DATABASE_URL must point at a *_test database"

os.environ.update({
    "APP_ENV": "test",
    "DATABASE_URL": TEST_DB,
    "SECRET_KEY": "test-secret-key-that-is-long-enough-1234567890",
    "GROQ_API_KEY": "test-key",
    "EMAIL_BACKEND": "smtp",
    "GMAIL_ADDRESS": "sipintar.test@gmail.com",
    "GMAIL_APP_PASSWORD": "abcd efgh ijkl mnop",
    "SCHEDULER_ENABLED": "false",
    "PUBLIC_BASE_URL": "http://testserver",
})

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from sqlalchemy.pool import StaticPool  # noqa: E402

from app import ai, clock, emailer, ratelimit  # noqa: E402
from app.db import Base, init_engine, make_engine  # noqa: E402
from app.main import app  # noqa: E402
from app.ratelimit import limiter  # noqa: E402

if TEST_DB == "sqlite://":
    engine = make_engine(TEST_DB, poolclass=StaticPool, connect_args={"check_same_thread": False})
else:
    engine = make_engine(TEST_DB)
init_engine(engine)


class FakeClock:
    def __init__(self):
        self.value = datetime(2026, 11, 18, 5, 0, tzinfo=UTC)  # Wednesday, 12:00 WIB

    def __call__(self):
        # Ticks so ordering by timestamp behaves like a real clock.
        self.value += timedelta(milliseconds=1)
        return self.value

    def set(self, iso: str):
        self.value = datetime.fromisoformat(iso.replace("Z", "+00:00"))

    def advance(self, **kw):
        self.value += timedelta(**kw)


@pytest.fixture(autouse=True)
def fresh_db():
    Base.metadata.drop_all(engine)
    Base.metadata.create_all(engine)
    limiter.reset()
    yield


@pytest.fixture
def fake_clock(monkeypatch):
    c = FakeClock()
    monkeypatch.setattr(clock, "now", c)
    return c


@pytest.fixture
def outbox(monkeypatch):
    sent = []
    monkeypatch.setattr(emailer, "transport_send", lambda to, email, unsubscribe_url=None: sent.append((to, email, unsubscribe_url)))
    return sent


@pytest.fixture
def ai_reply(monkeypatch):
    calls = []

    def fake(topic_id, history, tutor=False):
        calls.append((topic_id, history, tutor))
        return f"Jawaban untuk: {history[-1]['content'][:40]}"

    monkeypatch.setattr(ai, "chat_reply", fake)
    return calls


QUESTIONS = [
    {
        "index": i, "question": f"Soal nomor {i}?", "options": ["A", "B", "C", "D"], "answer_index": i % 4,
        "explanation": f"Karena {i}.", "concept": ("Rekursi", "Pointer", "Big O")[i % 3],
    }
    for i in range(15)
]


@pytest.fixture
def ai_quiz(monkeypatch):
    calls = []

    def fake(topic_id, difficulty, count, focus, material=None, concepts=None):
        calls.append({"topic_id": topic_id, "count": count, "material": material, "concepts": concepts})
        return [dict(q) for q in QUESTIONS[:count]]

    monkeypatch.setattr(ai, "generate_quiz", fake)
    return calls


@pytest.fixture
def client(fake_clock, outbox, monkeypatch):
    # Generous AI limits so rule tests can make many calls; test_ai.py covers the real ones.
    for kind in ratelimit.AI_LIMITS:
        monkeypatch.setitem(ratelimit.AI_LIMITS, kind, [(1000, 60)])
    return TestClient(app)


def code_from(outbox, email: str) -> str:
    for to, msg, _ in reversed(outbox):
        if to == email and "kode masuk" in msg.subject:
            return re.match(r"^(\d{4})", msg.subject).group(1)
    raise AssertionError("no OTP email")


def login(client, outbox, email="rina@kampus.ac.id", name="Rina", tz="Asia/Jakarta") -> dict:
    r = client.post("/auth/start", json={"name": name, "email": email, "timezone": tz})
    assert r.status_code == 200, r.text
    r = client.post("/auth/verify", json={"email": email, "code": code_from(outbox, email)})
    assert r.status_code == 200, r.text
    return {"Authorization": f"Bearer {r.json()['token']}"}


def ask(client, headers, conv_id=None, topic="pemrograman", content="Apa itu rekursi?"):
    if conv_id is None:
        conv_id = client.post("/chats", json={"topic_id": topic}, headers=headers).json()["id"]
    r = client.post(f"/chats/{conv_id}/messages", json={"content": content}, headers=headers)
    assert r.status_code == 200, r.text
    return conv_id, r.json()


def take_quiz(client, headers, topic="pemrograman", difficulty="medium", count=5, correct=None):
    quiz = client.post("/quizzes", json={"topic_id": topic, "difficulty": difficulty, "count": count}, headers=headers).json()
    correct = count if correct is None else correct
    answers = [q["answer_index"] if i < correct else (q["answer_index"] + 1) % 4 for i, q in enumerate(quiz["questions"])]
    r = client.post(f"/quizzes/{quiz['id']}/submit", json={"answers": answers}, headers=headers)
    assert r.status_code == 200, r.text
    return quiz, r.json()


def set_user(email="rina@kampus.ac.id", **values):
    from sqlalchemy import update

    from app.db import SessionLocal
    from app.models import User

    with SessionLocal() as db:
        db.execute(update(User).where(User.email == email).values(**values))
        db.commit()


def make_pdf(pages: list[str]) -> bytes:
    """Minimal valid PDF with one line of Helvetica text per page."""
    n = len(pages)
    kids = " ".join(f"{4 + 2 * i} 0 R" for i in range(n))
    objs = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        f"<< /Type /Pages /Kids [{kids}] /Count {n} >>".encode(),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    for i, text in enumerate(pages):
        stream = f"BT /F1 12 Tf 72 720 Td ({text}) Tj ET".encode() if text else b""
        objs.append(
            f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> "
            f"/Contents {5 + 2 * i} 0 R >>".encode()
        )
        objs.append(b"<< /Length %d >>\nstream\n" % len(stream) + stream + b"\nendstream")
    out, offsets = b"%PDF-1.4\n", []
    for i, obj in enumerate(objs, start=1):
        offsets.append(len(out))
        out += f"{i} 0 obj\n".encode() + obj + b"\nendobj\n"
    xref = len(out)
    out += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode()
    out += b"".join(f"{off:010d} 00000 n \n".encode() for off in offsets)
    out += f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode()
    return out
