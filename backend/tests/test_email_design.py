import re
from datetime import date

from app.email_templates import (
    otp_email, quiz_result_email, streak_repair_email, streak_reminder_email, vacation_ending_email, weekly_recap_email,
)

U = "http://x/u?token=a"


def _q(i, answer=0):
    return {"index": i, "question": f"Soal {i}?", "options": ["a", "b", "c", "d"], "answer_index": answer, "explanation": f"Karena {i}."}


def test_otp_shows_each_digit_and_a_copyable_code():
    e = otp_email("Rina", "6811")
    assert len(re.findall(r'data-digit="\d"', e.html)) == 4
    assert ">6811<" in e.html  # plain run of digits that copies as one string
    assert "Berlaku 10 menit" in e.html and "Sekali pakai" in e.html
    assert "tidak pernah meminta kode ini" in e.html and "tidak pernah meminta kode ini" in e.text


def test_reminders_have_an_open_app_button():
    for e in (streak_reminder_email("Rina", 0, 0, 30, U), streak_reminder_email("Rina", 7, 1, 30, U, due_cards=3)):
        assert 'href="sipintar://home"' in e.html and "Lanjut belajar" in e.html
    assert 'href="sipintar://home"' in vacation_ending_email("Rina", date(2026, 12, 12), 9, U).html


def test_streak_keep_shows_stat_tiles():
    html = streak_reminder_email("Rina", 7, 2, 30, U, due_cards=3).html
    assert "Streak freeze" in html and "Kartu ulang" in html and "Target harian" in html


def test_repair_shows_progress_and_deadline():
    e = streak_repair_email("Rina", 14, U)
    assert "0/2 kuis" in e.html and "23.59" in e.html and 'href="sipintar://streak-repair"' in e.html


def test_vacation_shows_return_date_tile():
    html = vacation_ending_email("Rina", date(2026, 12, 12), 9, U).html
    assert ">12<" in html and "Desember" in html and "Sabtu" in html


def test_quiz_caps_wrong_answers_and_colors_low_scores():
    qs = [_q(i) for i in range(8)]
    e = quiz_result_email("Rina", "pemrograman", "medium", 0, 8, 0, 0, qs, [1] * 8, U)
    assert e.html.count('data-wrong="1"') == 5
    assert "3 soal lainnya" in e.html and "Soal 8" not in e.html
    assert "Soal 8" in e.text  # plain text keeps the full list
    assert 'data-tone="low"' in e.html
    high = quiz_result_email("Rina", "pemrograman", "medium", 2, 2, 100, 50, [_q(0), _q(1, 1)], [0, 1], U)
    assert 'data-tone="high"' in high.html and 'data-wrong="1"' not in high.html


def test_weekly_recap_draws_seven_day_bars():
    e = weekly_recap_email("Rina", 240, 7, 5, 3, U, days=[0, 30, 60, 0, 90, 40, 20])
    assert e.html.count('data-bar="') == 7
    assert "Sen" in e.html and "Min" in e.html
    assert "Hari terbaik: Jumat, 90 XP" in e.html


def test_every_email_carries_its_3d_pose():
    q = [_q(0), _q(1, 1)]
    cases = {
        "pintar-face": otp_email("Rina", "6811"),
        "pintar-happy": streak_reminder_email("Rina", 0, 0, 30, U),
        "pintar-sleep": streak_reminder_email("Rina", 7, 1, 30, U),
        "pintar-think": streak_repair_email("Rina", 14, U),
        "pintar-hero": weekly_recap_email("Rina", 240, 7, 5, 3, U, days=[0, 30, 60, 0, 90, 40, 20]),
    }
    for pose, e in cases.items():
        assert f'src="cid:{pose}"' in e.html, pose
    assert 'src="cid:pintar-happy"' in vacation_ending_email("Rina", date(2026, 12, 12), 9, U).html
    assert 'src="cid:pintar-happy"' in quiz_result_email("Rina", "pemrograman", "medium", 2, 2, 100, 50, q, [0, 1], U).html
    assert 'src="cid:pintar-hero"' in quiz_result_email("Rina", "pemrograman", "medium", 7, 10, 70, 50, [_q(i) for i in range(10)], [0] * 7 + [1] * 3, U).html
    assert 'src="cid:pintar-think"' in quiz_result_email("Rina", "pemrograman", "medium", 0, 2, 0, 0, q, [1, 0], U).html


def test_rank_drop_email():
    from app.email_templates import rank_drop_email

    e = rank_drop_email("Rina", "Basis Data", "Ahli", "Mahir", 2, 81, U)
    assert e.subject == "Pangkat Basis Data turun ke Mahir dalam 2 hari"
    assert 'src="cid:pintar-think"' in e.html and 'href="sipintar://home"' in e.html
    assert "Satu kuis Basis Data" in e.text
    assert rank_drop_email("Rina", "Basis Data", "Ahli", "Mahir", 1, 80, U).subject == "Pangkat Basis Data turun ke Mahir besok"
