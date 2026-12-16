from sqlalchemy import select, update

from app import emailer
from app.db import SessionLocal
from app.email_templates import otp_email, quiz_result_email, streak_reminder_email, unsubscribe_page, weekly_recap_email
from app.models import EmailLog, User
from app.notifications import run_reminders
from app.security import make_unsubscribe_token, read_unsubscribe_token

from .conftest import ask, login, take_quiz


def _user(email="rina@kampus.ac.id"):
    with SessionLocal() as db:
        return db.scalar(select(User).where(User.email == email))


def _set(email="rina@kampus.ac.id", **values):
    with SessionLocal() as db:
        db.execute(update(User).where(User.email == email).values(**values))
        db.commit()


def test_unsubscribe_token_roundtrip_and_tamper():
    t = make_unsubscribe_token("abc", "weekly")
    assert read_unsubscribe_token(t) == ("abc", "weekly")
    payload, sig = t.split(".")
    forged = make_unsubscribe_token("abc", "streak").split(".")[0] + "." + sig
    assert read_unsubscribe_token(forged) is None
    assert read_unsubscribe_token("garbage") is None
    assert read_unsubscribe_token(make_unsubscribe_token("abc", "otp")) is None


def test_unsubscribe_endpoint_flips_flag(client, outbox):
    login(client, outbox)
    uid = _user().id
    r = client.get(f"/email/unsubscribe?token={make_unsubscribe_token(uid, 'quiz_result')}")
    assert r.status_code == 200 and "text/html" in r.headers["content-type"]
    u = _user()
    assert not u.notify_quiz_result and u.notify_streak and u.notify_weekly
    assert client.get("/email/unsubscribe?token=bad.token").status_code == 400
    assert client.post(f"/email/unsubscribe?token={make_unsubscribe_token(uid, 'weekly')}").status_code == 200
    assert not _user().notify_weekly


def test_streak_reminder_at_local_hour_once_per_day(client, outbox, ai_reply, fake_clock):
    login(client, outbox)  # Asia/Jakarta, reminder_hour 19
    outbox.clear()
    fake_clock.set("2026-11-18T11:00:00Z")  # 18:00 WIB
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-18T12:05:00Z")  # 19:05 WIB
    assert run_reminders(fake_clock.value) == 1
    to, msg, unsub = outbox[-1]
    assert to == "rina@kampus.ac.id" and msg.subject == "Sudah sempat belajar hari ini?"
    assert unsub and "/email/unsubscribe?token=" in unsub and unsub in msg.html
    fake_clock.set("2026-11-18T12:20:00Z")
    assert run_reminders(fake_clock.value) == 0
    with SessionLocal() as db:
        assert db.scalar(select(EmailLog.status).where(EmailLog.category == "streak")) == "sent"


def test_no_reminder_when_xp_earned_today_or_disabled(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    ask(client, h)
    outbox.clear()
    fake_clock.set("2026-11-18T12:05:00Z")
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-19T12:05:00Z")
    _set(notify_streak=False)
    assert run_reminders(fake_clock.value) == 0


def test_streak_copy_mentions_streak(client, outbox, ai_reply, fake_clock):
    h = login(client, outbox)
    ask(client, h)
    _set(streak_current=5, streak_longest=5)
    outbox.clear()
    fake_clock.set("2026-11-19T12:05:00Z")
    run_reminders(fake_clock.value)
    assert outbox[-1][1].subject == "Jangan putus streak 5 hari kamu"


def test_unverified_users_get_no_reminders(client, outbox, fake_clock):
    client.post("/auth/start", json={"name": "X", "email": "x@kampus.ac.id", "timezone": "Asia/Jakarta"})
    outbox.clear()
    fake_clock.set("2026-11-18T12:05:00Z")
    assert run_reminders(fake_clock.value) == 0


def test_weekly_recap_on_sunday(client, outbox, ai_quiz, fake_clock):
    h = login(client, outbox)
    take_quiz(client, h, difficulty="easy", count=5, correct=5)
    _set(notify_streak=False)
    outbox.clear()
    fake_clock.set("2026-11-21T12:05:00Z")  # Saturday 19:05 WIB
    assert run_reminders(fake_clock.value) == 0
    fake_clock.set("2026-11-22T12:05:00Z")  # Sunday 19:05 WIB
    assert run_reminders(fake_clock.value) == 1
    msg = outbox[-1][1]
    assert msg.subject == "Rekap belajarmu minggu ini"
    assert "70 XP" in msg.text and "peringkat 1" in msg.text and "Kuis selesai: 1" in msg.text
    assert msg.html.count('data-bar="') == 7 and 'data-bar="70"' in msg.html
    assert run_reminders(fake_clock.value) == 0


def test_quiz_result_email_lists_wrong_answers(client, outbox, ai_quiz):
    h = login(client, outbox)
    outbox.clear()
    _, res = take_quiz(client, h, difficulty="medium", count=5, correct=3)
    to, msg, unsub = outbox[-1]
    assert msg.subject == "Hasil kuis Pemrograman: nilai 60"
    assert "Soal 4" in msg.text and "Soal 5" in msg.text and "Soal 1:" not in msg.text
    assert "Karena 3." in msg.html and unsub

    _set(notify_quiz_result=False)
    outbox.clear()
    take_quiz(client, h)
    assert outbox == []


def test_failed_send_is_retried_up_to_three_times(client, outbox, fake_clock, monkeypatch):
    login(client, outbox)
    attempts = []

    def boom(to, email, unsubscribe_url=None):
        attempts.append(1)
        raise OSError("smtp down")

    monkeypatch.setattr(emailer, "transport_send", boom)
    fake_clock.set("2026-11-18T12:00:00Z")
    for minutes in (0, 15, 30, 45):
        fake_clock.set(f"2026-11-18T12:{minutes:02d}:00Z")
        run_reminders(fake_clock.value)
    assert len(attempts) == 3
    with SessionLocal() as db:
        row = db.scalar(select(EmailLog).where(EmailLog.category == "streak"))
        assert (row.status, row.attempts, row.error) == ("failed", 3, "OSError")


def test_templates_escape_and_avoid_dashes():
    emails = [
        streak_reminder_email("<b>Rina</b>", 0, 0, 30, "http://x/u?token=a"),
        streak_reminder_email("Rina", 12, 2, 30, "http://x/u?token=a"),
        weekly_recap_email("Rina", 0, 0, 0, None, "http://x/u"),
        quiz_result_email("Rina", "basis-data", "hard", 1, 2, 50, 20,
                          [{"index": 0, "question": "<script>", "options": ["a", "b", "c", "d"], "answer_index": 0, "explanation": "e"},
                           {"index": 1, "question": "q", "options": ["a", "b", "c", "d"], "answer_index": 1, "explanation": "e"}],
                          [1, 1], "http://x/u"),
    ]
    assert "<b>Rina</b>" not in emails[0].html and "&lt;b&gt;Rina&lt;/b&gt;" in emails[0].html
    assert "<script>" not in emails[3].html
    for e in emails:
        for part in (e.subject, e.text, e.html):
            assert "—" not in part and " -- " not in part
        assert "#FFFEF5" in e.html and "border-radius:24px" in e.html



def test_streak_reminder_embeds_images_as_related_parts():
    unsub = "http://x/u?token=a"
    email = streak_reminder_email("Rina", 6, 1, 30, unsub)
    msg = emailer._build("rina@kampus.ac.id", email, unsub)
    assert msg.get_content_type() == "multipart/alternative"
    assert msg["List-Unsubscribe"] == f"<{unsub}>" and msg["List-Unsubscribe-Post"] == "List-Unsubscribe=One-Click"
    plain, related = msg.get_payload()
    assert plain.get_content_type() == "text/plain" and plain.get_content().rstrip("\n") == email.text
    assert related.get_content_type() == "multipart/related"
    html, *images = related.get_payload()
    body = html.get_content()
    assert html.get_content_type() == "text/html" and len(images) == 2
    for part in images:
        assert part.get_content_type() == "image/png" and part.get_content_disposition() == "inline"
        assert part.get_payload(decode=True).startswith(b"\x89PNG")
        assert f'src="cid:{part["Content-ID"][1:-1]}"' in body
    assert {p.get_filename() for p in images} == {"sipintar-logo.png", "pintar-sleep.png"}
    assert 'alt="Pintar menunggumu belajar"' in body and 'alt="Logo Si Pintar"' in body
    assert 'src="cid:pintar-sleep"' not in body and 'src="cid:sipintar-logo"' not in body


def test_code_email_carries_logo_and_face_and_web_page_has_none():
    msg = emailer._build("rina@kampus.ac.id", otp_email("Rina", "123456"), None)
    images = [p for p in msg.walk() if p.get_content_maintype() == "image"]
    assert sorted(p.get_filename() for p in images) == ["pintar-face.png", "sipintar-logo.png"]
    assert "cid:" not in unsubscribe_page(True, "weekly")
