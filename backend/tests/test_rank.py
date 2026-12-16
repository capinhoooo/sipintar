from app import rank

from .conftest import login, take_quiz


def _topic(client, h, topic="pemrograman"):
    r = client.get("/me/rank", headers=h)
    assert r.status_code == 200, r.text
    return next(t for t in r.json()["topics"] if t["topic_id"] == topic)


def _rated(client, outbox, ai_quiz, fake_clock, day="2026-11-18"):
    fake_clock.set(f"{day}T03:00:00Z")
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=5)
    _, res = take_quiz(client, h, count=5, correct=5)
    return h, res


def test_tier_boundaries():
    assert [rank.TIERS[rank.tier_index(s)] for s in (0, 19, 20, 59, 60, 89, 90, 100)] == [
        "Pemula", "Pemula", "Dasar", "Cakap", "Mahir", "Ahli", "Master", "Master",
    ]


def test_fading_starts_after_seven_idle_days():
    assert rank.faded(80, 7) == 80
    assert rank.faded(80, 8) == 78
    assert rank.faded(80, 20) == 54
    assert rank.faded(5, 60) == 0


def test_days_until_drop():
    assert rank.days_until_drop(82, 0) == 9  # 82 -> 78 on idle day 9
    assert rank.days_until_drop(82, 8) == 1
    assert rank.days_until_drop(10, 0) is None  # Pemula cannot drop


def test_unrated_until_ten_answers(client, outbox, ai_quiz, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    _, first = take_quiz(client, h, count=5, correct=5)
    assert first["reward"]["rank_up"] is None
    t = _topic(client, h)
    assert (t["rated"], t["answers"], t["answers_needed"], t["tier"]) == (False, 5, 10, None)
    _, second = take_quiz(client, h, count=5, correct=5)
    assert second["reward"]["rank_up"] == {"topic_id": "pemrograman", "topic_name": "Pemrograman", "tier": "Master", "first_rating": True}
    t = _topic(client, h)
    assert (t["rated"], t["tier"], t["score"]) == (True, "Master", 100)


def test_recovery_is_not_rank_up(client, outbox, ai_quiz, fake_clock):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    fake_clock.set("2026-12-08T03:00:00Z")  # 20 idle days: 100 - 26 = 74
    assert _topic(client, h)["tier"] == "Mahir"
    _, res = take_quiz(client, h, count=5, correct=5)
    assert res["reward"]["rank_up"] is None
    t = _topic(client, h)
    assert (t["tier"], t["idle_days"]) == ("Master", 0)


def test_rank_survives_window_ageout(client, outbox, ai_quiz, fake_clock):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    fake_clock.set("2026-12-28T03:00:00Z")  # 40 idle days, answers left the 30-day window
    t = _topic(client, h)
    assert (t["rated"], t["score"], t["tier"]) == (True, 34, "Dasar")


def test_vacation_days_not_idle(client, outbox, ai_quiz, fake_clock):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    fake_clock.set("2026-11-19T03:00:00Z")
    assert client.post("/me/vacation", json={"days": 7}, headers=h).status_code == 200  # 19..25
    fake_clock.set("2026-12-04T03:00:00Z")  # 16 days later, 7 on vacation: idle 9
    t = _topic(client, h)
    assert (t["idle_days"], t["score"]) == (9, 96)


def test_overall_is_mean_of_rated_topics(client, outbox, ai_quiz, fake_clock):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    take_quiz(client, h, topic="basis-data", count=5, correct=2)
    take_quiz(client, h, topic="basis-data", count=5, correct=2)
    overall = client.get("/me/rank", headers=h).json()["overall"]
    assert overall["rated_topics"] == 2 and overall["score"] == 70 and overall["tier"] == "Mahir"


def test_race_freeze_once_per_week(client, outbox, ai_quiz, fake_clock):
    fake_clock.set("2026-11-11T03:00:00Z")  # last week
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=5)  # 95 XP
    fake_clock.set("2026-11-18T03:00:00Z")
    _, a = take_quiz(client, h, difficulty="easy", count=5, correct=3)  # 30 XP, behind
    assert a["reward"]["race_freeze_awarded"] is False
    _, b = take_quiz(client, h, count=5, correct=5)  # 125 XP, passes 95
    assert b["reward"]["race_freeze_awarded"] is True
    _, c = take_quiz(client, h, count=5, correct=5)
    assert c["reward"]["race_freeze_awarded"] is False
    race = client.get("/me/rank", headers=h).json()["race"]
    assert race["last_week"][-1] == 95 and race["beat_last_week"] is True
    assert race["this_week"][2] == 220 and race["this_week"][3] is None  # Wednesday is index 2


def test_no_freeze_without_opponent(client, outbox, ai_quiz, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    _, res = take_quiz(client, h, count=5, correct=5)
    assert res["reward"]["race_freeze_awarded"] is False
    race = client.get("/me/rank", headers=h).json()["race"]
    assert race["has_opponent"] is False


def test_existing_history_is_backfilled(client, outbox, ai_quiz, fake_clock):
    from sqlalchemy import delete

    from app.db import SessionLocal
    from app.models import TopicRank

    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    with SessionLocal() as db:  # history from before ranks existed
        db.execute(delete(TopicRank))
        db.commit()
    fake_clock.set("2026-11-20T03:00:00Z")
    t = _topic(client, h)
    assert (t["rated"], t["tier"], t["idle_days"]) == (True, "Master", 2)


def test_partial_practice_after_long_break_keeps_the_fade(client, outbox, ai_quiz, fake_clock):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    fake_clock.set("2026-12-28T03:00:00Z")  # 40 idle days: 34, answers left the window
    take_quiz(client, h, count=5, correct=0)  # 5 answers: not enough to re-rate
    t = _topic(client, h)
    assert (t["score"], t["tier"], t["idle_days"]) == (34, "Dasar", 0)


def test_lock_user_sees_fresh_values(client, outbox, fake_clock):
    from datetime import date

    from sqlalchemy import select, update

    from app.db import SessionLocal
    from app.gamification import lock_user
    from app.models import User

    login(client, outbox)
    with SessionLocal() as db:
        user = db.scalar(select(User))
        assert user.race_freeze_week is None
        with SessionLocal() as other:  # a concurrent request wins the race first
            other.execute(update(User).values(race_freeze_week=date(2026, 11, 16), streak_freezes=1))
            other.commit()
        locked = lock_user(db, user.id)
        assert (locked.race_freeze_week, locked.streak_freezes) == (date(2026, 11, 16), 1)


def test_no_freeze_claim_when_at_cap(client, outbox, ai_quiz, fake_clock):
    from .conftest import set_user

    fake_clock.set("2026-11-11T03:00:00Z")
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=5)
    fake_clock.set("2026-11-18T03:00:00Z")
    from datetime import date

    set_user(streak_freezes=2, streak_current=7, last_active_date=date(2026, 11, 17))  # unbroken streak, freezes full
    _, res = take_quiz(client, h, count=5, correct=5)
    _, res = take_quiz(client, h, count=5, correct=5)
    race = client.get("/me/rank", headers=h).json()["race"]
    assert res["reward"]["race_freeze_awarded"] is False
    assert race["beat_last_week"] is True and race["freeze_awarded"] is False


def test_rank_drop_reminder_does_not_build_the_full_view(client, outbox, ai_quiz, ai_reply, fake_clock, monkeypatch):
    h, _ = _rated(client, outbox, ai_quiz, fake_clock)
    fake_clock.set("2026-11-29T03:00:00Z")

    def boom(*a, **k):
        raise AssertionError("view() called")

    monkeypatch.setattr(rank, "view", boom)
    items = client.get("/me/notifications", headers=h).json()["items"]
    drop = next(i for i in items if i["kind"] == "rank_drop")
    assert drop["body"] == "Satu kuis Pemrograman cukup untuk menahan pangkat Master kamu."
