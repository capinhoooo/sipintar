from datetime import date

import pytest
from sqlalchemy import func, select

from app import ai
from app.db import SessionLocal
from app.models import ReviewCard
from app.review import MIN_EASE, apply_grade, next_interval

from .conftest import login, take_quiz


@pytest.mark.parametrize("grade,days", [("again", 1), ("hard", 2), ("good", 4), ("easy", 8)])
def test_first_review_intervals(grade, days):
    assert next_interval(0, 0, 2.5, grade) == days


def test_later_review_intervals():
    assert next_interval(1, 4, 2.5, "again") == 1
    assert next_interval(1, 4, 2.5, "hard") == 5     # round(4 * 1.2)
    assert next_interval(1, 4, 2.5, "good") == 10    # round(4 * 2.5)
    assert next_interval(1, 4, 2.5, "easy") == 13    # round(4 * 2.5 * 1.3)
    # Floors keep short intervals from collapsing.
    assert next_interval(1, 1, 1.3, "hard") == 2
    assert next_interval(1, 1, 1.3, "good") == 4
    assert next_interval(1, 1, 1.3, "easy") == 8
    assert next_interval(5, 300, 2.5, "easy") == 365


def test_exam_cap_limits_interval():
    assert next_interval(0, 0, 2.5, "easy", cap=3) == 3
    assert next_interval(3, 20, 2.5, "good", cap=1) == 1


def test_ease_and_lapses():
    card = ReviewCard(reps=0, interval_days=0, ease=2.5, lapses=0)
    now_day = date(2026, 11, 18)
    apply_grade(card, "again", now_day, None, None)
    # First review sets the interval only; ease and lapses start moving afterwards.
    assert (card.interval_days, card.ease, card.lapses, card.reps, card.due_date) == (1, 2.5, 0, 1, date(2026, 11, 19))
    apply_grade(card, "again", now_day, None, None)
    assert (card.ease, card.lapses) == (2.3, 1)
    apply_grade(card, "easy", now_day, None, None)
    assert card.ease == 2.45
    for _ in range(10):
        apply_grade(card, "hard", now_day, None, None)
    assert card.ease == MIN_EASE


def _cards():
    with SessionLocal() as db:
        return db.scalars(select(ReviewCard).order_by(ReviewCard.front)).all()


def test_wrong_answers_become_cards_due_tomorrow(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    quiz, _ = take_quiz(client, h, count=5, correct=3)
    cards = _cards()
    assert [c.front for c in cards] == ["Soal nomor 3?", "Soal nomor 4?"]
    c = cards[0]
    assert (c.source, c.source_ref, c.due_date, c.concept) == ("quiz", quiz["id"], date(2026, 11, 19), "Rekursi")
    assert c.options == ["A", "B", "C", "D"] and c.answer_index == 3 and c.back.startswith("D\n\nKarena 3.")

    s = client.get("/review/summary", headers=h).json()
    assert s["due_today"] == 0 and s["total"] == 2
    assert [f["date"] for f in s["forecast"]][:2] == ["2026-11-18", "2026-11-19"] and len(s["forecast"]) == 7
    assert [f["count"] for f in s["forecast"]] == [0, 2, 0, 0, 0, 0, 0]
    assert s["topics"] == [{"topic_id": "pemrograman", "due": 0, "total": 2}]
    assert client.get("/review/due", headers=h).json() == []


def test_grade_flow_awards_xp_and_schedules(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=3)
    card_id = _cards()[0].id
    r = client.post(f"/review/cards/{card_id}/grade", json={"grade": "good"}, headers=h)
    assert r.status_code == 409 and r.json()["detail"] == "Kartu ini belum jatuh tempo."

    fake_clock.advance(days=1)
    due = client.get("/review/due?limit=1", headers=h).json()
    assert len(due) == 1
    assert set(due[0]) == {
        "id", "topic_id", "concept", "source", "front", "back", "options", "answer_index", "interval_days", "reps",
        "due_date", "preview",
    }
    assert due[0]["preview"] == {"again": 1, "hard": 2, "good": 4, "easy": 8}

    r = client.post(f"/review/cards/{due[0]['id']}/grade", json={"grade": "good"}, headers=h)
    assert r.status_code == 200
    body = r.json()
    assert body["interval_days"] == 4 and body["next_due"] == "2026-11-23"
    assert body["card"]["reps"] == 1 and body["card"]["preview"] == {"again": 1, "hard": 5, "good": 10, "easy": 13}
    assert body["reward"]["xp_awarded"] == 2 and body["reward"]["streak_extended"]
    assert body["reward"]["streak_current"] == 2

    # Graded card is no longer due; the second one still is and overdue cards count toward today.
    fake_clock.advance(days=1)
    s = client.get("/review/summary", headers=h).json()
    assert s["due_today"] == 1 and s["forecast"][0]["count"] == 1
    assert client.post(f"/review/cards/{due[0]['id']}/grade", json={"grade": "easy"}, headers=h).status_code == 409
    assert client.post(f"/review/cards/{due[0]['id']}/grade", json={"grade": "meh"}, headers=h).status_code == 422


def test_review_ownership(client, outbox, ai_quiz, fake_clock):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    take_quiz(client, a, count=5, correct=3)
    fake_clock.advance(days=1)
    card_id = _cards()[0].id
    assert client.post(f"/review/cards/{card_id}/grade", json={"grade": "good"}, headers=b).status_code == 404
    assert client.get("/review/due", headers=b).json() == []
    assert client.get("/review/summary", headers=b).json()["total"] == 0
    assert client.get("/review/due", headers=a).json()[0]["id"]


def test_explain_adds_card_once(client, outbox, ai_quiz, monkeypatch):
    seen = []
    monkeypatch.setattr(ai, "explain_answer", lambda topic, q, chosen: seen.append((q["index"], chosen)) or {
        "why_wrong": "Karena keliru.", "why_right": "Karena benar.", "tip": "Ingat ini.",
    })
    h = login(client, outbox)
    quiz = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=h).json()
    q3 = quiz["questions"][3]
    wrong = (q3["answer_index"] + 1) % 4
    r = client.post(f"/quizzes/{quiz['id']}/explain", json={"question_index": 3, "chosen_index": wrong}, headers=h)
    assert r.status_code == 200 and r.json() == {"why_wrong": "Karena keliru.", "why_right": "Karena benar.", "tip": "Ingat ini."}
    assert seen == [(3, wrong)]
    client.post(f"/quizzes/{quiz['id']}/explain", json={"question_index": 3, "chosen_index": wrong}, headers=h)

    answers = [q["answer_index"] for q in quiz["questions"]]
    answers[3] = wrong
    assert client.post(f"/quizzes/{quiz['id']}/submit", json={"answers": answers}, headers=h).status_code == 200
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(ReviewCard)) == 1


def test_explain_validation_and_ownership(client, outbox, ai_quiz, monkeypatch):
    monkeypatch.setattr(ai, "explain_answer", lambda *a: {"why_wrong": "a", "why_right": "b", "tip": "c"})
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    quiz = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=a).json()
    right = quiz["questions"][0]["answer_index"]
    url = f"/quizzes/{quiz['id']}/explain"
    assert client.post(url, json={"question_index": 0, "chosen_index": (right + 1) % 4}, headers=b).status_code == 404
    r = client.post(url, json={"question_index": 0, "chosen_index": right}, headers=a)
    assert r.status_code == 400 and "sudah benar" in r.json()["detail"]
    assert client.post(url, json={"question_index": 7, "chosen_index": 0}, headers=a).status_code == 422
    r = client.post(url, json={"question_index": 0, "chosen_index": 4}, headers=a)
    assert r.status_code == 422 and r.json()["detail"] == "Pilihan jawaban harus angka 0 sampai 3."


def test_explain_ai_failure(client, outbox, ai_quiz, monkeypatch):
    def boom(*a):
        raise ai.AIError

    monkeypatch.setattr(ai, "explain_answer", boom)
    h = login(client, outbox)
    quiz = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=h).json()
    right = quiz["questions"][1]["answer_index"]
    r = client.post(f"/quizzes/{quiz['id']}/explain", json={"question_index": 1, "chosen_index": (right + 1) % 4}, headers=h)
    assert r.status_code == 502 and r.json()["detail"]
