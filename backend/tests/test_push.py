from .conftest import ask, login


def _items(client, h):
    r = client.get("/me/notifications", headers=h)
    assert r.status_code == 200, r.text
    return r.json()["items"]


def test_endpoint_lists_streak_reminder(client, outbox, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")  # 10:00 WIB, before the reminder hour
    h = login(client, outbox)
    items = _items(client, h)
    assert [i["kind"] for i in items] == ["streak"]
    assert items[0]["title"] == "Sudah sempat belajar hari ini?"
    assert items[0]["body"] == "Satu pertanyaan atau satu kuis singkat cukup untuk memulai streak baru."
    assert items[0]["key"].startswith("streak:") and items[0]["key"].endswith(":2026-11-18")
    assert items[0]["deep_link"] is None


def test_endpoint_empty_after_xp(client, outbox, ai_reply, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    ask(client, h)
    assert _items(client, h) == []


def test_endpoint_respects_streak_toggle(client, outbox, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    client.patch("/me", json={"notify_streak": False}, headers=h)
    assert _items(client, h) == []


def test_endpoint_weekly_on_sunday(client, outbox, fake_clock):
    fake_clock.set("2026-11-22T03:00:00Z")  # Sunday
    h = login(client, outbox)
    weekly = [i for i in _items(client, h) if i["kind"] == "weekly"]
    assert len(weekly) == 1
    assert weekly[0]["title"] == "Rekap belajarmu minggu ini"
    assert weekly[0]["body"].startswith("0 XP, streak 0 hari, 0 kuis.")


def test_endpoint_vacation_only_ending(client, outbox, fake_clock):
    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    assert client.post("/me/vacation", json={"days": 3}, headers=h).status_code == 200  # 18..20
    assert _items(client, h) == []
    fake_clock.set("2026-11-19T03:00:00Z")
    items = _items(client, h)
    assert [i["kind"] for i in items] == ["vacation_end"]
    assert items[0]["title"] == "Besok hari terakhir Mode Libur"
    assert items[0]["body"] == "Mulai Sabtu, 21 November, streak kembali dihitung."


def test_endpoint_requires_auth(client):
    assert client.get("/me/notifications").status_code == 401


def test_endpoint_sends_no_email(client, outbox, fake_clock):
    fake_clock.set("2026-11-18T12:05:00Z")  # 19:05 WIB, the reminder hour
    h = login(client, outbox)
    outbox.clear()
    _items(client, h)
    assert outbox == []


def test_rank_drop_reminder_once_even_on_study_day(client, outbox, ai_quiz, ai_reply, fake_clock):
    from app.notifications import run_reminders

    from .conftest import take_quiz

    fake_clock.set("2026-11-18T03:00:00Z")
    h = login(client, outbox)
    take_quiz(client, h, count=5, correct=5)
    take_quiz(client, h, count=5, correct=5)  # Pemrograman rated Master (100), drops below 90 on idle day 13
    fake_clock.set("2026-11-29T03:00:00Z")  # idle 11: drop in 2 days
    ask(client, h)  # chat XP does not count as practice and does not silence the warning
    drops = [i for i in _items(client, h) if i["kind"] == "rank_drop"]
    assert len(drops) == 1
    assert drops[0]["title"] == "Pangkat Pemrograman turun ke Ahli dalam 2 hari"
    assert drops[0]["key"].endswith(":pemrograman:2026-12-01")
    outbox.clear()
    fake_clock.set("2026-11-29T12:05:00Z")  # Sunday 19:05 WIB, the weekly recap goes out too
    run_reminders(fake_clock.value)
    assert [m.subject for _, m, _ in outbox if m.subject.startswith("Pangkat")] == ["Pangkat Pemrograman turun ke Ahli dalam 2 hari"]
    outbox.clear()
    fake_clock.set("2026-11-30T12:05:00Z")  # same drop date: no second rank email (the streak reminder may go out)
    run_reminders(fake_clock.value)
    assert not [m for _, m, _ in outbox if m.subject.startswith("Pangkat")]
    assert [i["key"] for i in _items(client, h) if i["kind"] == "rank_drop"] == [drops[0]["key"]]
