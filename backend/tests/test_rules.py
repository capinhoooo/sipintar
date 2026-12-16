from datetime import date

import pytest

from app.gamification import (
    advance_streak,
    chat_xp,
    effective_streak,
    grade,
    level_for_xp,
    quiz_xp,
    score_percent,
)


@pytest.mark.parametrize("xp,expected", [
    (0, (1, 0, 50)), (49, (1, 49, 50)), (50, (2, 0, 100)), (149, (2, 99, 100)),
    (150, (3, 0, 150)), (300, (4, 0, 200)), (1240, (7, 190, 350)),
])
def test_level_math(xp, expected):
    assert level_for_xp(xp) == expected


@pytest.mark.parametrize("correct,total,diff,xp", [
    (8, 10, "easy", 80), (8, 10, "medium", 120), (8, 10, "hard", 160),
    (10, 10, "hard", 220), (5, 5, "easy", 70), (1, 5, "medium", 15), (0, 5, "hard", 0),
])
def test_quiz_xp(correct, total, diff, xp):
    assert quiz_xp(correct, total, diff) == xp


def test_chat_xp_cap():
    assert [chat_xp(x) for x in (0, 18, 19, 20, 30)] == [2, 2, 1, 0, 0]


def test_grade_and_score():
    qs = [{"answer_index": a} for a in (0, 1, 2)]
    assert grade(qs, [0, 1, -1]) == 2
    assert score_percent(2, 3) == 67
    assert score_percent(1, 3) == 33


D = date(2026, 11, 18)


def d(n):
    return date.fromordinal(D.toordinal() + n)


def test_streak_first_and_consecutive():
    s = advance_streak(None, 0, 0, D)
    assert (s.streak, s.freezes, s.extended) == (1, 0, True)
    s = advance_streak(D, 1, 0, d(1))
    assert (s.streak, s.extended) == (2, True)


def test_streak_same_day_and_backwards_tz_noop():
    assert advance_streak(D, 4, 1, D) == advance_streak(D, 4, 1, d(-1))
    assert not advance_streak(D, 4, 1, D).extended


def test_missed_day_consumes_freeze():
    s = advance_streak(D, 5, 1, d(2))
    assert (s.streak, s.freezes) == (6, 0)


def test_two_missed_days_consume_two_freezes():
    s = advance_streak(D, 5, 2, d(3))
    assert (s.streak, s.freezes) == (6, 0)


def test_missed_without_freeze_resets():
    s = advance_streak(D, 5, 0, d(2))
    assert (s.streak, s.freezes) == (1, 0)
    # More missed days than freezes: freezes burn and the streak still breaks.
    s = advance_streak(D, 9, 1, d(3))
    assert (s.streak, s.freezes) == (1, 0)


def test_every_seventh_day_grants_freeze_capped_at_two():
    assert advance_streak(D, 6, 0, d(1)).freezes == 1
    assert advance_streak(D, 13, 1, d(1)).freezes == 2
    assert advance_streak(D, 20, 2, d(1)).freezes == 2
    assert advance_streak(D, 7, 0, d(1)).freezes == 0


def test_effective_streak_view():
    assert effective_streak(None, 0, 0, D) == (0, 0)
    assert effective_streak(D, 5, 0, D) == (5, 0)
    assert effective_streak(D, 5, 0, d(1)) == (5, 0)
    assert effective_streak(D, 5, 1, d(2)) == (5, 0)
    assert effective_streak(D, 5, 0, d(2)) == (0, 0)
