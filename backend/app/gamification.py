from dataclasses import dataclass
from datetime import date, datetime, timedelta

from sqlalchemy import case, func, select
from sqlalchemy.orm import Session

from . import clock, rank
from .catalog import (
    ASK_QUESTIONS_TARGET,
    BADGES,
    BADGES_BY_ID,
    DIFFICULTY_MULTIPLIER,
    TOPIC_IDS,
)
from .models import QuizAttempt, User, UserBadge, XpEvent
from .vacation import excused_days

CHAT_XP = 2
CHAT_XP_DAILY_CAP = 20
QUIZ_XP_PER_CORRECT = 10
PERFECT_BONUS = 20
MAX_FREEZES = 2
FREEZE_EVERY = 7
REVIEW_XP = 2
REPAIR_MIN_STREAK = 3
REPAIR_QUIZZES = 2
REPAIR_COOLDOWN_DAYS = 30


def round_half_up(x: float) -> int:
    return int(x + 0.5)


def level_for_xp(xp: int) -> tuple[int, int, int]:
    """Returns (level, xp inside level, span of level). Level n spans 50*n XP, so it starts at 25*n*(n-1)."""
    n = 1
    while 25 * n * (n + 1) <= xp:
        n += 1
    start = 25 * n * (n - 1)
    return n, xp - start, 50 * n


def chat_xp(chat_xp_today: int) -> int:
    return max(0, min(CHAT_XP, CHAT_XP_DAILY_CAP - chat_xp_today))


def quiz_xp(correct: int, total: int, difficulty: str) -> int:
    xp = round_half_up(QUIZ_XP_PER_CORRECT * correct * DIFFICULTY_MULTIPLIER[difficulty])
    return xp + (PERFECT_BONUS if total > 0 and correct == total else 0)


def score_percent(correct: int, total: int) -> int:
    return round_half_up(100 * correct / total) if total else 0


@dataclass(frozen=True)
class StreakState:
    streak: int
    freezes: int
    extended: bool


def advance_streak(last: date | None, streak: int, freezes: int, today: date, excused: int = 0) -> StreakState:
    """Applies one XP-earning action on `today`. Each missed day burns a freeze; if they run out the streak restarts.
    `excused` vacation days inside the gap are not missed."""
    if last is not None and today <= last:
        # Already extended today, or the user moved to an earlier timezone.
        return StreakState(streak, freezes, False)
    if last is None:
        streak = 1
    else:
        missed = (today - last).days - 1 - excused
        if missed > freezes:
            streak, freezes = 1, 0
        else:
            streak, freezes = streak + 1, freezes - missed
    if streak % FREEZE_EVERY == 0:
        freezes = min(MAX_FREEZES, freezes + 1)
    return StreakState(streak, freezes, True)


def effective_streak(last: date | None, streak: int, freezes: int, today: date, excused: int = 0) -> tuple[int, int]:
    """Read-only view of what the streak and freezes are today, before any action."""
    if last is None:
        return 0, freezes
    missed = (today - last).days - 1 - excused
    if missed <= 0:
        return streak, freezes
    if missed > freezes:
        return 0, 0
    return streak, freezes - missed


def streak_state(db: Session, user: User, today: date) -> tuple[int, int]:
    excused = excused_days(db, user.id, user.last_active_date, today)
    return effective_streak(user.last_active_date, user.streak_current, user.streak_freezes, today, excused)


def check_streak_break(db: Session, user: User, today: date) -> None:
    """Materializes a broken streak and opens a repair offer for today when eligible. Caller commits."""
    last = user.last_active_date
    if last is None or user.streak_current == 0:
        return
    missed = (today - last).days - 1 - excused_days(db, user.id, last, today)
    if missed <= user.streak_freezes:
        return
    lost = user.streak_current
    # Zeroing keeps the same semantics as the lazy view and stops the break from being detected again.
    user.streak_current, user.streak_freezes = 0, 0
    used = user.streak_repair_used_on
    if lost >= REPAIR_MIN_STREAK and (used is None or (today - used).days >= REPAIR_COOLDOWN_DAYS):
        user.streak_lost_value, user.streak_lost_on, user.streak_repair_progress = lost, today, 0


def repair_available(user: User, today: date) -> bool:
    return user.streak_lost_on == today and user.streak_lost_value is not None


def repair_view(user: User, now: datetime) -> dict:
    today = clock.local_date(now, user.timezone)
    available = repair_available(user, today)
    expires_at = None
    if available:
        _, end = clock.local_day_bounds_utc(today, user.timezone)
        expires_at = clock.to_iso(end - timedelta(seconds=1))
    return {
        "available": available,
        "lost_streak": user.streak_lost_value if available else None,
        "quizzes_done": min(user.streak_repair_progress, REPAIR_QUIZZES) if available else 0,
        "quizzes_needed": REPAIR_QUIZZES,
        "expires_at": expires_at,
        "repaired": user.streak_repair_used_on == today,
    }


def advance_repair(db: Session, user: User, today: date, now: datetime) -> list[dict] | None:
    """Counts a submitted quiz toward an open offer. Returns newly earned badges when the streak is restored."""
    if not repair_available(user, today):
        return None
    user.streak_repair_progress += 1
    if user.streak_repair_progress < REPAIR_QUIZZES:
        return None
    # Today's quiz already started a fresh streak of 1, so the restored streak includes today.
    user.streak_current = user.streak_lost_value + 1
    user.streak_longest = max(user.streak_longest, user.streak_current)
    user.last_active_date = today
    user.streak_repair_used_on = today
    user.streak_lost_value, user.streak_lost_on = None, None
    db.flush()
    return evaluate_badges(db, user, now)


def grade(questions: list[dict], answers: list[int]) -> int:
    return sum(1 for q, a in zip(questions, answers, strict=True) if a == q["answer_index"])


def _today_counts(db: Session, user_id: str, today: date) -> tuple[int, int, int]:
    xp, quizzes, questions = db.execute(
        select(
            func.coalesce(func.sum(XpEvent.amount), 0),
            func.coalesce(func.sum(case((XpEvent.source == "quiz", 1), else_=0)), 0),
            func.coalesce(func.sum(case((XpEvent.source == "chat", 1), else_=0)), 0),
        ).where(XpEvent.user_id == user_id, XpEvent.local_date == today)
    ).one()
    return int(xp), int(quizzes), int(questions)


def quest_states(db: Session, user: User, today: date) -> list[dict]:
    xp, quizzes, questions = _today_counts(db, user.id, today)
    goal = user.daily_goal_xp
    raw = [
        ("earn_xp", f"Kumpulkan {goal} XP", xp, goal),
        ("finish_quiz", "Selesaikan 1 kuis", quizzes, 1),
        ("ask_questions", f"Ajukan {ASK_QUESTIONS_TARGET} pertanyaan", questions, ASK_QUESTIONS_TARGET),
    ]
    return [
        {"id": qid, "title": title, "progress": min(p, t), "target": t, "done": p >= t}
        for qid, title, p, t in raw
    ]


def _badge_conditions(db: Session, user: User) -> dict:
    def exists(stmt) -> bool:
        return db.execute(stmt.limit(1)).first() is not None

    uid = user.id
    return {
        "first_question": lambda: exists(select(XpEvent.id).where(XpEvent.user_id == uid, XpEvent.source == "chat")),
        "first_quiz": lambda: exists(select(QuizAttempt.id).where(QuizAttempt.user_id == uid)),
        "perfect_score": lambda: exists(select(QuizAttempt.id).where(QuizAttempt.user_id == uid, QuizAttempt.score == 100)),
        "hard_mode": lambda: exists(
            select(QuizAttempt.id).where(
                QuizAttempt.user_id == uid, QuizAttempt.difficulty == "hard", QuizAttempt.score >= 80
            )
        ),
        "streak_3": lambda: user.streak_longest >= 3,
        "streak_7": lambda: user.streak_longest >= 7,
        "streak_30": lambda: user.streak_longest >= 30,
        "xp_500": lambda: user.xp_total >= 500,
        "xp_1000": lambda: user.xp_total >= 1000,
        "explorer": lambda: db.scalar(
            select(func.count(func.distinct(XpEvent.topic_id))).where(
                XpEvent.user_id == uid, XpEvent.topic_id.in_(TOPIC_IDS)
            )
        )
        >= len(TOPIC_IDS),
    }


def badge_view(badge_id: str, earned_at: datetime | None) -> dict:
    return {**BADGES_BY_ID[badge_id], "earned_at": clock.to_iso(earned_at) if earned_at else None}


def evaluate_badges(db: Session, user: User, now: datetime) -> list[dict]:
    earned = set(db.scalars(select(UserBadge.badge_id).where(UserBadge.user_id == user.id)))
    new = []
    for badge_id, check in _badge_conditions(db, user).items():
        if badge_id not in earned and check():
            db.add(UserBadge(user_id=user.id, badge_id=badge_id, earned_at=now))
            new.append(badge_view(badge_id, now))
    return new


def lock_user(db: Session, user_id: str) -> User:
    # Serializes XP updates per user (no-op on SQLite, row lock on MySQL).
    # populate_existing: the request already loaded this user, and a plain locked SELECT would keep those stale values.
    return db.execute(
        select(User).where(User.id == user_id).with_for_update().execution_options(populate_existing=True)
    ).scalar_one()


def award(
    db: Session, user_id: str, source: str, topic_id: str, now: datetime, amount: int | None = None, ref_id: str | None = None
) -> dict:
    """Records an activity and its XP inside the caller's transaction. amount=None means a chat question."""
    user = lock_user(db, user_id)
    today = clock.local_date(now, user.timezone)
    check_streak_break(db, user, today)
    quests_before = {q["id"]: q["done"] for q in quest_states(db, user, today)}
    level_before = level_for_xp(user.xp_total)[0]

    if amount is None:
        chat_today = db.scalar(
            select(func.coalesce(func.sum(XpEvent.amount), 0)).where(
                XpEvent.user_id == user.id, XpEvent.local_date == today, XpEvent.source == "chat"
            )
        )
        amount = chat_xp(int(chat_today))

    db.add(XpEvent(user_id=user.id, source=source, topic_id=topic_id, amount=amount, local_date=today, ref_id=ref_id, created_at=now))
    extended = False
    if amount > 0:
        user.xp_total += amount
        excused = excused_days(db, user.id, user.last_active_date, today)
        st = advance_streak(user.last_active_date, user.streak_current, user.streak_freezes, today, excused)
        if st.extended:
            extended = True
            user.streak_current, user.streak_freezes, user.last_active_date = st.streak, st.freezes, today
            user.streak_longest = max(user.streak_longest, st.streak)
    db.flush()

    rank_up = rank.on_practice(db, user, topic_id, today, now) if source in ("quiz", "review") else None
    race_freeze = rank.maybe_award_race_freeze(db, user, today) if amount > 0 else False
    new_badges = evaluate_badges(db, user, now)
    quests_completed = [q for q in quest_states(db, user, today) if q["done"] and not quests_before[q["id"]]]
    level = level_for_xp(user.xp_total)[0]
    return {
        "xp_awarded": amount,
        "streak_current": streak_state(db, user, today)[0],
        "streak_extended": extended,
        "level": level,
        "leveled_up": level > level_before,
        "new_badges": new_badges,
        "quests_completed": quests_completed,
        "streak_repaired": False,
        "rank_up": rank_up,
        "race_freeze_awarded": race_freeze,
    }


def empty_reward(db: Session, user: User, now: datetime) -> dict:
    today = clock.local_date(now, user.timezone)
    return {
        "xp_awarded": 0,
        "streak_current": streak_state(db, user, today)[0],
        "streak_extended": False,
        "level": level_for_xp(user.xp_total)[0],
        "leveled_up": False,
        "new_badges": [],
        "quests_completed": [],
        "streak_repaired": False,
        "rank_up": None,
        "race_freeze_awarded": False,
    }


def progress(db: Session, user: User, now: datetime) -> dict:
    today = clock.local_date(now, user.timezone)
    level, level_xp, needed = level_for_xp(user.xp_total)
    streak, freezes = streak_state(db, user, today)

    start = today - timedelta(days=6)
    per_day = dict(
        db.execute(
            select(XpEvent.local_date, func.sum(XpEvent.amount))
            .where(XpEvent.user_id == user.id, XpEvent.local_date >= start, XpEvent.local_date <= today)
            .group_by(XpEvent.local_date)
        ).all()
    )
    week = [{"date": (d := start + timedelta(days=i)).isoformat(), "xp": int(per_day.get(d, 0))} for i in range(7)]

    earned = dict(db.execute(select(UserBadge.badge_id, UserBadge.earned_at).where(UserBadge.user_id == user.id)).all())
    badges = [badge_view(b["id"], earned.get(b["id"])) for b in BADGES]

    quiz_stats = {
        t: (int(n), int(best or 0))
        for t, n, best in db.execute(
            select(QuizAttempt.topic_id, func.count(), func.max(QuizAttempt.score))
            .where(QuizAttempt.user_id == user.id)
            .group_by(QuizAttempt.topic_id)
        ).all()
    }
    asked = dict(
        db.execute(
            select(XpEvent.topic_id, func.count())
            .where(XpEvent.user_id == user.id, XpEvent.source == "chat")
            .group_by(XpEvent.topic_id)
        ).all()
    )
    topics_progress = [
        {
            "topic_id": t,
            "quizzes_done": quiz_stats.get(t, (0, 0))[0],
            "best_score": quiz_stats.get(t, (0, 0))[1],
            "questions_asked": int(asked.get(t, 0)),
        }
        for t in TOPIC_IDS
    ]

    return {
        "xp_total": user.xp_total,
        "level": level,
        "level_xp": level_xp,
        "level_xp_needed": needed,
        "streak_current": streak,
        "streak_longest": user.streak_longest,
        "streak_freezes": freezes,
        "streak_extended_today": user.last_active_date == today,
        "today_xp": week[-1]["xp"],
        "daily_goal_xp": user.daily_goal_xp,
        "week": week,
        "quests": quest_states(db, user, today),
        "badges": badges,
        "topics_progress": topics_progress,
        "streak_repair_available": repair_available(user, today),
    }
