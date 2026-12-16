import re
from sqlalchemy import select

from app.config import get_settings
from app.db import SessionLocal
from app.models import AuthSession, OtpCode, User

from .conftest import code_from, login

EMAIL = "rina@kampus.ac.id"


def start(client, email=EMAIL, name="Rina", tz="Asia/Jakarta"):
    return client.post("/auth/start", json={"name": name, "email": email, "timezone": tz})


def verify(client, code, email=EMAIL):
    return client.post("/auth/verify", json={"email": email, "code": code})


def test_full_flow_and_logout(client, outbox):
    r = start(client, email="Rina@Kampus.ac.id")
    assert r.json() == {"status": "code_sent", "expires_in": 600}
    to, msg, unsub = outbox[-1]
    assert to == EMAIL and unsub is None
    code = code_from(outbox, EMAIL)
    assert code in msg.text and code in msg.html

    r = verify(client, code)
    assert r.status_code == 200
    token, user = r.json()["token"], r.json()["user"]
    assert user["email"] == EMAIL and user["timezone"] == "Asia/Jakarta" and user["daily_goal_xp"] == 30
    assert user["created_at"].endswith("Z")
    h = {"Authorization": f"Bearer {token}"}
    assert client.get("/me", headers=h).json()["id"] == user["id"]

    with SessionLocal() as db:
        assert db.scalar(select(AuthSession.token_hash)) != token
        otp = db.scalar(select(OtpCode))
        assert code not in otp.code_hash and otp.used_at is not None

    assert client.post("/auth/logout", headers=h).status_code == 204
    r = client.get("/me", headers=h)
    assert r.status_code == 401 and r.json()["detail"]


def test_code_is_single_use(client, outbox):
    start(client)
    code = code_from(outbox, EMAIL)
    assert verify(client, code).status_code == 200
    assert verify(client, code).status_code == 400


def test_wrong_code_and_attempt_limit(client, outbox):
    start(client)
    code = code_from(outbox, EMAIL)
    wrong = "0000" if code != "0000" else "1111"
    for _ in range(5):
        r = verify(client, wrong)
        assert r.status_code == 400
    assert "terlalu banyak" in r.json()["detail"].lower()
    assert verify(client, code).status_code == 400


def test_code_expires_after_10_minutes(client, outbox, fake_clock):
    start(client)
    code = code_from(outbox, EMAIL)
    fake_clock.advance(minutes=10, seconds=1)
    assert verify(client, code).status_code == 400


def test_new_code_invalidates_previous(client, outbox):
    start(client)
    first = code_from(outbox, EMAIL)
    start(client)
    second = code_from(outbox, EMAIL)
    if first != second:
        assert verify(client, first).status_code == 400
    assert verify(client, second).status_code == 200


def test_rate_limit_per_email(client, outbox, fake_clock):
    for _ in range(3):
        assert start(client).status_code == 200
    r = start(client)
    assert r.status_code == 429 and r.json()["detail"]
    fake_clock.advance(minutes=10, seconds=1)
    assert start(client).status_code == 200


def test_rate_limit_per_ip(client, outbox):
    for i in range(10):
        assert start(client, email=f"u{i}@kampus.ac.id").status_code == 200
    assert start(client, email="u99@kampus.ac.id").status_code == 429


def test_profile_changes_apply_only_after_verify(client, outbox):
    login(client, outbox)
    start(client, name="Penyusup", tz="Europe/London")
    with SessionLocal() as db:
        u = db.scalar(select(User))
        assert (u.name, u.timezone) == ("Rina", "Asia/Jakarta")
    # The code email greets the stored name, not the caller-supplied one.
    assert "Penyusup" not in outbox[-1][1].text
    verify(client, code_from(outbox, EMAIL))
    with SessionLocal() as db:
        u = db.scalar(select(User))
        assert (u.name, u.timezone) == ("Penyusup", "Europe/London")


def test_unknown_email_gets_same_error(client, outbox):
    r = verify(client, "1234", email="nobody@kampus.ac.id")
    assert r.status_code == 400 and r.json()["detail"] == "Kode salah atau sudah kedaluwarsa."


def test_validation_errors_are_indonesian_strings(client, outbox):
    r = client.post("/auth/start", json={"name": "Rina", "email": "bukan-email", "timezone": "Asia/Jakarta"})
    assert r.status_code == 422 and r.json() == {"detail": "Format email tidak valid."}
    r = client.post("/auth/start", json={"name": "Rina", "email": EMAIL, "timezone": "Mars/Olympus"})
    assert r.json() == {"detail": "Zona waktu tidak dikenali."}
    r = verify(client, "12ab")
    assert r.json() == {"detail": "Kode harus 4 digit angka."}
    assert verify(client, "123456").json() == {"detail": "Kode harus 4 digit angka."}
    r = client.post("/auth/start", content=b"{bad json", headers={"content-type": "application/json"})
    assert r.status_code == 422 and r.json() == {"detail": "Format JSON tidak valid."}
    assert client.get("/nope").json() == {"detail": "Data tidak ditemukan."}


def test_bad_tokens_rejected(client, outbox):
    assert client.get("/me").status_code == 401
    assert client.get("/me", headers={"Authorization": "Bearer nope"}).status_code == 401
    assert client.get("/me", headers={"Authorization": "Bearer " + "x" * 500}).status_code == 401


def test_session_expiry(client, outbox, fake_clock):
    h = login(client, outbox)
    fake_clock.advance(days=181)
    assert client.get("/me", headers=h).status_code == 401


def test_email_not_configured_returns_503(client, outbox, monkeypatch):
    monkeypatch.setattr(get_settings(), "gmail_app_password", "")
    r = start(client)
    assert r.status_code == 503 and r.json()["detail"]


def test_codes_are_four_digits(client, outbox):
    from app.security import new_otp

    codes = {new_otp() for _ in range(300)}
    assert all(len(c) == 4 and c.isdigit() for c in codes) and len(codes) > 100
    start(client)
    code = code_from(outbox, EMAIL)
    msg = outbox[-1][1]
    assert msg.subject.startswith(f"{code} ")
    assert re.findall(r'data-digit="(\d)"', msg.html) == list(code) and f">{code}<" in msg.html


def test_daily_code_cap_per_email(client, outbox, fake_clock):
    for _ in range(3):
        for _ in range(3):
            assert start(client).status_code == 200
        fake_clock.advance(minutes=10, seconds=1)
    assert start(client).status_code == 200  # 10th code in 24h
    fake_clock.advance(minutes=10, seconds=1)
    r = start(client)
    assert r.status_code == 429 and "besok" in r.json()["detail"]
    fake_clock.advance(hours=24)
    assert start(client).status_code == 200
