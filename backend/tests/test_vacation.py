from datetime import date

from sqlalchemy import select

from app.db import SessionLocal
from app.models import ReviewCard
from app.notifications import run_reminders

from .conftest import ask, login, set_user, take_quiz


def _start(client, h, days=3):
    return client.post("/me/vacation", json={"days": days}, headers=h)


def _due_dates():
    with SessionLocal() as db:
        return sorted(db.scalars(select(ReviewCard.due_date)))


def test_activate_shape_conflict_and_validation(client, outbox):
    h = login(client, outbox)
    me = client.get("/me", headers=h).json()
    assert (me["vacation_start"], me["vacation_end"], me["vacation_uses_left"]) == (None, None, 2)
    r = _start(client, h, 3)
    assert r.status_code == 200
    assert (r.json()["vacation_start"], r.json()["vacation_end"], r.json()["vacation_uses_left"]) == ("2026-11-18", "2026-11-20", 1)
    r = _start(client, h, 7)
    assert r.status_code == 409 and r.json()["detail"] == "Mode Libur sedang aktif."
    r = client.post("/me/vacation", json={"days": 5}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Lama libur harus 3, 7, atau 14 hari."
    assert client.delete("/me/vacation", headers=login(client, outbox, email="budi@kampus.ac.id", name="Budi")).status_code == 409


def test_streak_survives_vacation_without_burning_freezes(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    ask(client, h)
    set_user(streak_current=5, streak_longest=5, streak_freezes=1)
    _start(client, h, 3)  # 18..20
    fake_clock.set("2026-11-21T05:00:00Z")  # Saturday: 19 and 20 were vacation days
    p = client.get("/me/progress", headers=h).json()
    assert (p["streak_current"], p["streak_freezes"]) == (5, 1)
    assert client.get("/me", headers=h).json()["vacation_start"] is None
    _, res = ask(client, h)
    assert res["reward"]["streak_current"] == 6 and res["reward"]["streak_extended"]
    p = client.get("/me/progress", headers=h).json()
    assert (p["streak_current"], p["streak_freezes"]) == (6, 1)


def test_missed_days_after_vacation_still_count(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    ask(client, h)
    set_user(streak_current=5, streak_longest=5, streak_freezes=0)
    _start(client, h, 3)
    fake_clock.set("2026-11-22T05:00:00Z")  # the 21st was a normal missed day
    assert client.get("/me/progress", headers=h).json()["streak_current"] == 0


def test_quota_two_per_183_days(client, outbox, fake_clock):
    h = login(client, outbox)
    _start(client, h, 3)
    fake_clock.set("2026-11-21T05:00:00Z")
    assert _start(client, h, 3).json()["vacation_uses_left"] == 0
    fake_clock.set("2026-11-25T05:00:00Z")
    r = _start(client, h, 3)
    assert r.status_code == 409 and "2 kali" in r.json()["detail"]
    fake_clock.set("2027-05-21T05:00:00Z")  # 184 days after the first start; the 180 day session has expired
    assert _start(client, login(client, outbox), 7).status_code == 200


def test_cards_shift_and_early_end_pulls_them_back(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=4)
    assert _due_dates() == [date(2026, 11, 19)]
    _start(client, h, 7)  # 18..24
    assert _due_dates() == [date(2026, 11, 26)]

    fake_clock.set("2026-11-20T05:00:00Z")
    r = client.delete("/me/vacation", headers=h)
    assert r.status_code == 200
    # Vacation now covers 18..19; the 5 unused days are given back.
    assert (r.json()["vacation_start"], r.json()["vacation_uses_left"]) == (None, 1)
    assert _due_dates() == [date(2026, 11, 21)]
    assert client.delete("/me/vacation", headers=h).status_code == 409


def test_same_day_cancel_does_not_use_quota(client, outbox, ai_quiz):
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=4)
    _start(client, h, 14)
    r = client.delete("/me/vacation", headers=h).json()
    assert (r["vacation_start"], r["vacation_end"], r["vacation_uses_left"]) == (None, None, 2)
    assert _due_dates() == [date(2026, 11, 19)]


def test_leaderboard_marks_vacation(client, outbox, ai_reply):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    ask(client, a)
    ask(client, b)
    _start(client, b, 3)
    entries = {e["name"]: e["on_vacation"] for e in client.get("/leaderboard", headers=a).json()["entries"]}
    assert entries == {"Rina": False, "Budi": True}


def test_emails_skipped_and_ending_notice(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    _start(client, h, 3)  # 18..20
    outbox.clear()
    take_quiz(client, h)
    assert outbox == []  # no quiz result email while on vacation

    fake_clock.set("2026-11-18T12:05:00Z")
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-19T12:05:00Z")
    assert run_reminders(fake_clock.value) == 1
    msg = outbox[-1][1]
    assert msg.subject == "Besok hari terakhir Mode Libur" and "Sabtu, 21 November" in msg.text
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-20T12:05:00Z")
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-21T12:05:00Z")  # back to normal: streak reminder again
    assert run_reminders(fake_clock.value) == 1
