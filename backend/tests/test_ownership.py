from sqlalchemy import func, select

from app.db import SessionLocal
from app.models import Conversation, Message, OtpCode, QuizAttempt, User, XpEvent

from .conftest import ask, login, take_quiz


def test_users_cannot_touch_each_others_data(client, outbox, ai_reply, ai_quiz):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    conv, _ = ask(client, a)
    quiz, res = take_quiz(client, a)
    attempt_id = res["attempt"]["id"]
    other_quiz = client.post("/quizzes", json={"topic_id": "pemrograman", "difficulty": "easy", "count": 5}, headers=a).json()

    assert client.get(f"/chats/{conv}", headers=b).status_code == 404
    assert client.post(f"/chats/{conv}/messages", json={"content": "hai"}, headers=b).status_code == 404
    assert client.delete(f"/chats/{conv}", headers=b).status_code == 404
    assert client.post(f"/quizzes/{other_quiz['id']}/submit", json={"answers": [0] * 5}, headers=b).status_code == 404
    assert client.get(f"/quizzes/attempts/{attempt_id}", headers=b).status_code == 404
    assert client.get("/chats", headers=b).json() == []
    assert client.get("/quizzes/attempts", headers=b).json() == []

    # Owner still has everything.
    assert client.get(f"/chats/{conv}", headers=a).status_code == 200
    detail = client.get(f"/quizzes/attempts/{attempt_id}", headers=a).json()
    assert detail["quiz"]["id"] == quiz["id"] and len(detail["answers"]) == 5
    assert len(client.get("/chats", headers=a).json()) == 1


def test_chat_list_filter_order_and_delete(client, outbox, ai_reply):
    h = login(client, outbox)
    c1, _ = ask(client, h, topic="basis-data")
    c2, _ = ask(client, h, topic="pemrograman")
    ask(client, h, c1, content="lagi")
    chats = client.get("/chats", headers=h).json()
    assert [c["id"] for c in chats] == [c1, c2]
    assert [c["id"] for c in client.get("/chats?topic_id=pemrograman", headers=h).json()] == [c2]
    assert client.get("/chats?topic_id=fisika", headers=h).status_code == 422
    assert client.delete(f"/chats/{c1}", headers=h).status_code == 204
    assert client.get(f"/chats/{c1}", headers=h).status_code == 404
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(Message).where(Message.conversation_id == c1)) == 0


def test_delete_me_removes_everything(client, outbox, ai_reply, ai_quiz):
    a = login(client, outbox)
    b = login(client, outbox, email="budi@kampus.ac.id", name="Budi")
    ask(client, a)
    take_quiz(client, a)
    ask(client, b)
    assert client.delete("/me", headers=a).status_code == 204
    assert client.get("/me", headers=a).status_code == 401
    with SessionLocal() as db:
        assert db.scalar(select(func.count()).select_from(User)) == 1
        for model in (Conversation, QuizAttempt, XpEvent, OtpCode):
            owners = set(db.scalars(select(model.user_id)))
            assert owners <= {db.scalar(select(User.id))}
    assert client.get("/me", headers=b).status_code == 200
