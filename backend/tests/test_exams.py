from app.mastery import projection

from .conftest import login, take_quiz

EXAM = {"topic_id": "pemrograman", "title": "UTS Pemrograman", "exam_date": "2026-11-28", "intensity": "normal"}


def test_projection_formula():
    assert projection(60, 10) == {"santai": 70, "normal": 77, "ngebut": 84}
    assert projection(60, 30) == {"santai": 74, "normal": 84, "ngebut": 94}
    assert projection(95, 30)["ngebut"] == 99
    assert projection(40, 0) == {"santai": 40, "normal": 40, "ngebut": 40}


def test_exam_view_from_quiz_history(client, outbox, ai_quiz):
    h = login(client, outbox)
    # Questions 0..4 test Rekursi, Pointer, Big O, Rekursi, Pointer; the last two are answered wrong.
    take_quiz(client, h, count=5, correct=3)
    r = client.post("/exams", json=EXAM, headers=h)
    assert r.status_code == 200
    e = r.json()
    assert set(e) == {"id", "topic_id", "title", "exam_date", "days_left", "intensity", "mastery", "concepts", "projected", "plan_today"}
    assert (e["days_left"], e["mastery"]) == (10, 60)
    assert e["concepts"] == [
        {"concept": "Pointer", "mastery": 50, "status": "ok"},
        {"concept": "Rekursi", "mastery": 50, "status": "ok"},
        {"concept": "Big O", "mastery": 100, "status": "ok"},
    ]
    assert e["projected"] == {"santai": 70, "normal": 77, "ngebut": 84}
    # Two wrong-answer cards are due before the exam: ceil(2 / 10) = 1 card, 1 quiz.
    assert e["plan_today"] == {"cards": 1, "minutes": 6, "quiz_concept": "Pointer"}


def test_empty_topic_and_focus_status(client, outbox, ai_quiz):
    h = login(client, outbox)
    e = client.post("/exams", json={**EXAM, "topic_id": "basis-data", "intensity": "ngebut"}, headers=h).json()
    assert e["mastery"] == 0 and e["concepts"] == [] and e["plan_today"] == {"cards": 0, "minutes": 10, "quiz_concept": None}
    take_quiz(client, h, topic="struktur-data", count=5, correct=0)
    e = client.post("/exams", json={**EXAM, "topic_id": "struktur-data"}, headers=h).json()
    assert {c["status"] for c in e["concepts"]} == {"focus"} and e["plan_today"]["quiz_concept"]


def test_one_active_exam_per_topic_and_dates(client, outbox, fake_clock):
    h = login(client, outbox)
    first = client.post("/exams", json=EXAM, headers=h).json()
    r = client.post("/exams", json={**EXAM, "exam_date": "2026-12-05"}, headers=h)
    assert r.status_code == 409 and r.json()["detail"]
    assert client.post("/exams", json={**EXAM, "topic_id": "basis-data"}, headers=h).status_code == 200
    r = client.post("/exams", json={**EXAM, "topic_id": "jaringan-komputer", "exam_date": "2026-11-17"}, headers=h)
    assert r.status_code == 422 and "sebelum hari ini" in r.json()["detail"]
    assert client.post("/exams", json={**EXAM, "topic_id": "jaringan-komputer", "exam_date": "2028-01-01"}, headers=h).status_code == 422
    assert client.post("/exams", json={**EXAM, "topic_id": "jaringan-komputer", "intensity": "santuy"}, headers=h).status_code == 422
    r = client.post("/exams", json={**EXAM, "topic_id": "jaringan-komputer", "title": " "}, headers=h)
    assert r.status_code == 422 and r.json()["detail"] == "Judul wajib diisi, maksimal 60 karakter."

    assert [e["topic_id"] for e in client.get("/exams", headers=h).json()] == ["pemrograman", "basis-data"]
    # After the exam day passes, the topic is free for a new exam and the old one leaves the list.
    fake_clock.set("2026-11-29T05:00:00Z")
    assert client.get("/exams", headers=h).json() == []
    assert client.post("/exams", json={**EXAM, "exam_date": "2026-12-20"}, headers=h).status_code == 200
    assert client.patch(f"/exams/{first['id']}", json={"exam_date": "2026-12-21"}, headers=h).status_code == 409


def test_patch_delete_and_ownership(client, outbox):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    exam = client.post("/exams", json=EXAM, headers=a).json()
    r = client.patch(f"/exams/{exam['id']}", json={"intensity": "santai", "exam_date": "2026-12-02"}, headers=a)
    assert r.status_code == 200 and (r.json()["intensity"], r.json()["days_left"]) == ("santai", 14)
    assert client.patch(f"/exams/{exam['id']}", json={"title": None}, headers=a).status_code == 422
    assert client.patch(f"/exams/{exam['id']}", json={"intensity": "ngebut"}, headers=b).status_code == 404
    assert client.delete(f"/exams/{exam['id']}", headers=b).status_code == 404
    assert client.get("/exams", headers=b).json() == []
    assert client.delete(f"/exams/{exam['id']}", headers=a).status_code == 204
    assert client.get("/exams", headers=a).json() == []


def test_exam_caps_review_intervals(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=4)
    fake_clock.advance(days=1)  # 19th, card due
    client.post("/exams", json={**EXAM, "exam_date": "2026-11-23"}, headers=h)  # 4 days left -> cap 2
    card = client.get("/review/due", headers=h).json()[0]
    assert card["preview"] == {"again": 1, "hard": 2, "good": 2, "easy": 2}
    r = client.post(f"/review/cards/{card['id']}/grade", json={"grade": "easy"}, headers=h).json()
    assert r["interval_days"] == 2 and r["next_due"] == "2026-11-21"
