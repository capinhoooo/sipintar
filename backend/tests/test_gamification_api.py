from sqlalchemy import select, update

from app.db import SessionLocal
from app.models import User

from .conftest import ask, login, take_quiz


def _set_user(email, **values):
    with SessionLocal() as db:
        db.execute(update(User).where(User.email == email).values(**values))
        db.commit()


def test_chat_xp_cap_quest_and_first_badge(client, outbox, ai_reply):
    h = login(client, outbox)
    conv, res = ask(client, h)
    r = res["reward"]
    assert r["xp_awarded"] == 2 and r["streak_extended"] and r["streak_current"] == 1
    assert [b["id"] for b in r["new_badges"]] == ["first_question"]
    assert r["quests_completed"] == []

    ask(client, h, conv)
    _, res = ask(client, h, conv)
    assert [q["id"] for q in res["reward"]["quests_completed"]] == ["ask_questions"]
    assert not res["reward"]["streak_extended"]

    total = 6
    for _ in range(8):
        _, res = ask(client, h, conv)
        total += res["reward"]["xp_awarded"]
    assert total == 20
    _, res = ask(client, h, conv)
    assert res["reward"]["xp_awarded"] == 0

    p = client.get("/me/progress", headers=h).json()
    assert p["today_xp"] == 20 and p["xp_total"] == 20
    q = {x["id"]: x for x in p["quests"]}
    assert q["ask_questions"]["done"] and q["ask_questions"]["progress"] == 3
    assert q["earn_xp"]["progress"] == 20 and not q["earn_xp"]["done"]
    pemrograman = next(t for t in p["topics_progress"] if t["topic_id"] == "pemrograman")
    assert pemrograman["questions_asked"] == 12


def test_chat_title_and_history(client, outbox, ai_reply):
    h = login(client, outbox)
    long_q = "Bagaimana cara kerja " + "indeks B-tree " * 10
    conv, _ = ask(client, h, content=long_q)
    ask(client, h, conv, content="Pertanyaan kedua")
    detail = client.get(f"/chats/{conv}", headers=h).json()
    assert len(detail["conversation"]["title"]) <= 60
    assert detail["conversation"]["message_count"] == 4
    assert [m["role"] for m in detail["messages"]] == ["user", "assistant", "user", "assistant"]
    assert detail["messages"][2]["content"] == "Pertanyaan kedua"
    # The model sees prior turns plus the new question.
    assert [m["role"] for m in ai_reply[-1][1]] == ["user", "assistant", "user"]


def test_quiz_grading_reward_and_conflict(client, outbox, ai_quiz):
    h = login(client, outbox)
    quiz, res = take_quiz(client, h, difficulty="medium", count=10, correct=8)
    a, r = res["attempt"], res["reward"]
    assert (a["correct"], a["total"], a["score"]) == (8, 10, 80)
    assert r["xp_awarded"] == 120
    assert r["level"] == 2 and r["leveled_up"]
    ids = {b["id"] for b in r["new_badges"]}
    assert ids == {"first_quiz"}
    assert {q["id"] for q in r["quests_completed"]} == {"finish_quiz", "earn_xp"}

    again = client.post(f"/quizzes/{quiz['id']}/submit", json={"answers": [0] * 10}, headers=h)
    assert again.status_code == 409 and again.json()["detail"]


def test_quiz_wrong_answer_count_and_bad_values(client, outbox, ai_quiz):
    h = login(client, outbox)
    quiz = client.post("/quizzes", json={"topic_id": "basis-data", "difficulty": "easy", "count": 5}, headers=h).json()
    r = client.post(f"/quizzes/{quiz['id']}/submit", json={"answers": [0, 1]}, headers=h)
    assert r.status_code == 422
    r = client.post(f"/quizzes/{quiz['id']}/submit", json={"answers": [0, 1, 2, 3, 4]}, headers=h)
    assert r.status_code == 422 and isinstance(r.json()["detail"], str)


def test_perfect_and_hard_mode_badges(client, outbox, ai_quiz):
    h = login(client, outbox)
    _, res = take_quiz(client, h, difficulty="hard", count=5, correct=5)
    assert res["reward"]["xp_awarded"] == 120
    ids = {b["id"] for b in res["reward"]["new_badges"]}
    assert {"first_quiz", "perfect_score", "hard_mode"} <= ids

    h2 = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    _, res = take_quiz(client, h2, difficulty="hard", count=5, correct=3)
    ids = {b["id"] for b in res["reward"]["new_badges"]}
    assert "hard_mode" not in ids and "perfect_score" not in ids


def test_xp_badges(client, outbox, ai_quiz):
    h = login(client, outbox)
    for _ in range(3):
        _, res = take_quiz(client, h, difficulty="hard", count=15, correct=15)
    # 3 * (300 + 20) = 960
    p = client.get("/me/progress", headers=h).json()
    earned = {b["id"] for b in p["badges"] if b["earned_at"]}
    assert p["xp_total"] == 960 and "xp_500" in earned and "xp_1000" not in earned
    assert len(p["badges"]) == 10


def test_explorer_badge(client, outbox, ai_reply):
    h = login(client, outbox)
    topics = [t["id"] for t in client.get("/topics").json()]
    assert len(topics) == 6
    for t in topics[:-1]:
        _, res = ask(client, h, topic=t)
        assert "explorer" not in {b["id"] for b in res["reward"]["new_badges"]}
    _, res = ask(client, h, topic=topics[-1])
    assert "explorer" in {b["id"] for b in res["reward"]["new_badges"]}


def test_streak_follows_local_midnight_jakarta(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox, tz="Asia/Jakarta")
    fake_clock.set("2026-11-18T16:30:00Z")  # 23:30 WIB, Nov 18
    _, res = ask(client, h)
    assert res["reward"]["streak_current"] == 1
    fake_clock.set("2026-11-18T17:30:00Z")  # 00:30 WIB, Nov 19
    _, res = ask(client, h)
    assert res["reward"]["streak_extended"] and res["reward"]["streak_current"] == 2


def test_streak_same_instants_are_one_day_in_los_angeles(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox, tz="America/Los_Angeles")
    fake_clock.set("2026-11-18T16:30:00Z")  # 08:30 PST
    ask(client, h)
    fake_clock.set("2026-11-18T17:30:00Z")
    _, res = ask(client, h)
    assert not res["reward"]["streak_extended"] and res["reward"]["streak_current"] == 1


def test_seven_day_streak_grants_freeze_and_badges(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    earned = set()
    for day in range(7):
        _, res = ask(client, h)
        earned |= {b["id"] for b in res["reward"]["new_badges"]}
        fake_clock.advance(days=1)
    fake_clock.advance(days=-1)
    p = client.get("/me/progress", headers=h).json()
    assert p["streak_current"] == 7 and p["streak_freezes"] == 1 and p["streak_extended_today"]
    assert {"streak_3", "streak_7"} <= earned
    assert len(p["week"]) == 7 and all(d["xp"] == 2 for d in p["week"])


def test_freeze_covers_missed_day_then_reset(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    ask(client, h)
    _set_user("rina@kampus.ac.id", streak_current=10, streak_longest=10, streak_freezes=1)

    fake_clock.advance(days=2)  # one missed day
    p = client.get("/me/progress", headers=h).json()
    assert (p["streak_current"], p["streak_freezes"], p["streak_extended_today"]) == (10, 0, False)
    _, res = ask(client, h)
    assert res["reward"]["streak_current"] == 11

    fake_clock.advance(days=2)  # missed again, no freeze left
    assert client.get("/me/progress", headers=h).json()["streak_current"] == 0
    _, res = ask(client, h)
    assert res["reward"]["streak_current"] == 1
    p = client.get("/me/progress", headers=h).json()
    assert p["streak_longest"] == 11


def test_zero_xp_quiz_does_not_extend_streak(client, outbox, ai_quiz):
    h = login(client, outbox)
    _, res = take_quiz(client, h, count=5, correct=0)
    assert res["reward"]["xp_awarded"] == 0 and not res["reward"]["streak_extended"]
    q = {x["id"]: x for x in client.get("/me/progress", headers=h).json()["quests"]}
    assert q["finish_quiz"]["done"]


def test_quests_reset_at_local_midnight(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    for _ in range(3):
        ask(client, h)
    assert all(q["done"] for q in client.get("/me/progress", headers=h).json()["quests"] if q["id"] == "ask_questions")
    fake_clock.advance(days=1)
    q = {x["id"]: x for x in client.get("/me/progress", headers=h).json()["quests"]}
    assert q["ask_questions"]["progress"] == 0 and not q["ask_questions"]["done"]


def test_daily_goal_changes_quest_target(client, outbox, ai_reply):
    h = login(client, outbox)
    assert client.patch("/me", json={"daily_goal_xp": 10}, headers=h).status_code == 200
    q = {x["id"]: x for x in client.get("/me/progress", headers=h).json()["quests"]}
    assert q["earn_xp"]["target"] == 10 and q["earn_xp"]["title"] == "Kumpulkan 10 XP"
    assert client.patch("/me", json={"daily_goal_xp": 15}, headers=h).status_code == 422
    assert client.patch("/me", json={"reminder_hour": None}, headers=h).status_code == 422


def test_leaderboard_weekly_names_only(client, outbox, ai_quiz, fake_clock):
    fake_clock.set("2026-11-18T05:00:00Z")  # Wednesday
    h1 = login(client, outbox)
    h2 = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    h3 = login(client, outbox, email="sari@kampus.ac.id", name="Sari")
    take_quiz(client, h1, difficulty="easy", count=5, correct=2)  # 20
    take_quiz(client, h2, difficulty="easy", count=5, correct=5)  # 70

    lb = client.get("/leaderboard", headers=h1).json()
    assert lb["week_start"] == "2026-11-16"
    assert [(e["rank"], e["name"], e["xp"], e["is_me"]) for e in lb["entries"]] == [(1, "Budi", 70, False), (2, "Rina", 20, True)]
    assert lb["me"] == {"rank": 2, "xp": 20}
    assert "email" not in str(lb) and "kampus" not in str(lb)
    assert client.get("/leaderboard", headers=h3).json()["me"] == {"rank": None, "xp": 0}

    fake_clock.set("2026-11-22T16:59:00Z")  # Sunday 23:59 WIB, same week
    assert len(client.get("/leaderboard", headers=h1).json()["entries"]) == 2
    fake_clock.set("2026-11-22T17:00:00Z")  # Monday 00:00 WIB, reset
    lb = client.get("/leaderboard", headers=h1).json()
    assert lb["week_start"] == "2026-11-23" and lb["entries"] == []


def test_simpler_mode(client, outbox, ai_reply):
    h = login(client, outbox)
    conv = client.post("/chats", json={"topic_id": "struktur-data"}, headers=h).json()["id"]
    r = client.post(f"/chats/{conv}/messages", json={"content": "", "mode": "simpler"}, headers=h)
    assert r.status_code == 400

    ask(client, h, conv, content="Apa itu stack?")
    r = client.post(f"/chats/{conv}/messages", json={"mode": "simpler"}, headers=h)
    assert r.status_code == 200
    body = r.json()
    assert body["user_message"]["content"] == "Jelaskan lebih sederhana"
    assert body["reward"]["xp_awarded"] == 0
    assert "sederhana" in ai_reply[-1][1][-1]["content"]

    r = client.post(f"/chats/{conv}/messages", json={"content": "", "mode": "normal"}, headers=h)
    assert r.status_code == 422


def test_progress_shape(client, outbox):
    h = login(client, outbox)
    p = client.get("/me/progress", headers=h).json()
    assert set(p) == {
        "xp_total", "level", "level_xp", "level_xp_needed", "streak_current", "streak_longest", "streak_freezes",
        "streak_extended_today", "today_xp", "daily_goal_xp", "week", "quests", "badges", "topics_progress",
        "streak_repair_available",
    }
    assert (p["level"], p["level_xp"], p["level_xp_needed"]) == (1, 0, 50)
    assert p["week"][-1]["date"] == "2026-11-18"
    assert [q["id"] for q in p["quests"]] == ["earn_xp", "finish_quiz", "ask_questions"]
    with SessionLocal() as db:
        assert db.scalar(select(User.xp_total)) == 0



def test_quiz_concepts_snap_to_known_names(client, outbox, ai_quiz, monkeypatch):
    from app import ai
    from tests.conftest import QUESTIONS
    headers = login(client, outbox)
    client.post("/quizzes", headers=headers, json={"topic_id": "pemrograman", "difficulty": "medium", "count": 5})

    def variant(topic_id, difficulty, count, focus, material=None, concepts=None):
        names = ["rekursi", "Big-O", "Graf"]
        return [dict(q, concept=names[i % 3]) for i, q in enumerate(QUESTIONS[:count])]

    monkeypatch.setattr(ai, "generate_quiz", variant)
    r = client.post("/quizzes", headers=headers, json={"topic_id": "pemrograman", "difficulty": "medium", "count": 5})
    assert [q["concept"] for q in r.json()["questions"]][:3] == ["Rekursi", "Big O", "Graf"]
