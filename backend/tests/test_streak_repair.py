from datetime import date

from app.notifications import run_reminders

from .conftest import ask, login, set_user, take_quiz

# Fake clock starts Wednesday 2026-11-18 12:00 WIB; 11-17 is the missed day.
BROKEN_14 = dict(streak_current=14, streak_longest=14, streak_freezes=0, last_active_date=date(2026, 11, 16))


def _repair(client, h):
    return client.get("/me/streak-repair", headers=h).json()


def test_offer_then_two_quizzes_restore_streak(client, outbox, ai_quiz):
    h = login(client, outbox)
    set_user(**BROKEN_14)
    assert _repair(client, h) == {
        "available": True, "lost_streak": 14, "quizzes_done": 0, "quizzes_needed": 2,
        "expires_at": "2026-11-18T16:59:59Z", "repaired": False,
    }
    p = client.get("/me/progress", headers=h).json()
    assert p["streak_current"] == 0 and p["streak_repair_available"]

    _, res = take_quiz(client, h)
    assert res["reward"]["streak_current"] == 1 and res["reward"]["streak_repaired"] is False
    assert _repair(client, h)["quizzes_done"] == 1

    _, res = take_quiz(client, h)
    assert res["reward"]["streak_repaired"] is True and res["reward"]["streak_current"] == 15
    assert _repair(client, h) == {
        "available": False, "lost_streak": None, "quizzes_done": 0, "quizzes_needed": 2, "expires_at": None, "repaired": True,
    }
    p = client.get("/me/progress", headers=h).json()
    assert (p["streak_current"], p["streak_longest"], p["streak_repair_available"]) == (15, 15, False)

    _, res = take_quiz(client, h)
    assert res["reward"]["streak_repaired"] is False and res["reward"]["streak_current"] == 15


def test_break_detected_on_first_action_counts_that_quiz(client, outbox, ai_quiz):
    h = login(client, outbox)
    set_user(**BROKEN_14)
    take_quiz(client, h)
    assert _repair(client, h)["quizzes_done"] == 1


def test_offer_expires_at_local_midnight(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    set_user(**BROKEN_14)
    assert _repair(client, h)["available"]
    fake_clock.set("2026-11-18T17:00:00Z")  # 00:00 WIB on the 19th
    r = _repair(client, h)
    assert not r["available"] and not r["repaired"]
    take_quiz(client, h)
    take_quiz(client, h)
    assert client.get("/me/progress", headers=h).json()["streak_current"] == 1


def test_chat_does_not_count_toward_repair(client, outbox, ai_reply):
    h = login(client, outbox)
    set_user(**BROKEN_14)
    ask(client, h)
    ask(client, h)
    assert _repair(client, h)["quizzes_done"] == 0


def test_no_offer_for_short_streak_cooldown_or_freeze(client, outbox):
    h = login(client, outbox)
    set_user(**{**BROKEN_14, "streak_current": 2})
    assert not _repair(client, h)["available"]

    set_user(**{**BROKEN_14, "streak_repair_used_on": date(2026, 10, 30)})  # 19 days ago
    assert not _repair(client, h)["available"]
    assert client.get("/me/progress", headers=h).json()["streak_current"] == 0

    set_user(**{**BROKEN_14, "streak_repair_used_on": date(2026, 10, 19)})  # 30 days ago
    assert _repair(client, h)["available"]

    set_user(**{**BROKEN_14, "streak_freezes": 1, "streak_lost_on": None, "streak_lost_value": None})
    assert not _repair(client, h)["available"]
    assert client.get("/me/progress", headers=h).json()["streak_current"] == 14


def test_break_is_recorded_once(client, outbox, fake_clock):
    h = login(client, outbox)
    set_user(**BROKEN_14)
    assert _repair(client, h)["available"]
    fake_clock.advance(days=1)
    # The next day there is no new offer for the same old break.
    assert not _repair(client, h)["available"]


def test_repair_email_replaces_streak_reminder(client, outbox, fake_clock):
    login(client, outbox)
    set_user(**BROKEN_14)
    outbox.clear()
    fake_clock.set("2026-11-18T12:05:00Z")  # 19:05 WIB
    assert run_reminders(fake_clock.value) == 1
    to, msg, unsub = outbox[-1]
    assert msg.subject == "Streak 14 harimu bisa dipulihkan hari ini"
    assert "sipintar://streak-repair" in msg.html and "15 hari" in msg.text and unsub
    assert run_reminders(fake_clock.value) == 0

    set_user(notify_streak=False, streak_lost_on=date(2026, 11, 19))
    fake_clock.set("2026-11-19T12:05:00Z")
    assert run_reminders(fake_clock.value) == 0
