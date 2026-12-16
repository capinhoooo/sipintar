"""Personal mastery rank per topic with fading, and the this-week-vs-last-week race."""
from datetime import date, datetime, timedelta

from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from . import clock
from .catalog import TOPIC_IDS, TOPICS_BY_ID
from .mastery import WINDOW_DAYS, topic_mastery
from .models import QuizAttempt, TopicRank, User, Vacation, XpEvent

TIERS = ("Pemula", "Dasar", "Cakap", "Mahir", "Ahli", "Master")
TIER_FLOORS = (0, 20, 40, 60, 80, 90)
RATED_AFTER = 10
GRACE_DAYS = 7
FADE_PER_DAY = 2
RACE_MIN_OPPONENT_XP = 30
MAX_FREEZES = 2
FOCUS_SHOWN = 3


def tier_index(score: float) -> int:
    return max(i for i, floor in enumerate(TIER_FLOORS) if score >= floor)


def faded(score: float, idle: int) -> float:
    return max(0.0, score - FADE_PER_DAY * max(0, idle - GRACE_DAYS))


def days_until_drop(score: float, idle: int) -> int | None:
    """Idle days from now until the faded score falls below its current tier floor; None at the lowest tier."""
    tier = tier_index(faded(score, idle))
    if tier == 0:
        return None
    floor, d = TIER_FLOORS[tier], 1
    while faded(score, idle + d) >= floor:
        d += 1
    return d


def idle_days(db: Session, user: User, last: date, today: date) -> int:
    """Days after `last` up to today that were not vacation days."""
    if today <= last:
        return 0
    lo, hi = last + timedelta(days=1), today
    excused: set[date] = set()
    for start, end in db.execute(
        select(Vacation.start_date, Vacation.end_date).where(
            Vacation.user_id == user.id, Vacation.end_date >= lo, Vacation.start_date <= hi
        )
    ):
        d = max(start, lo)
        while d <= min(end, hi):
            excused.add(d)
            d += timedelta(days=1)
    return (today - last).days - len(excused)


def window_answers(db: Session, user_id: str, topic_id: str, now: datetime) -> int:
    return int(db.scalar(
        select(func.coalesce(func.sum(QuizAttempt.total), 0)).where(
            QuizAttempt.user_id == user_id, QuizAttempt.topic_id == topic_id,
            QuizAttempt.created_at >= now - timedelta(days=WINDOW_DAYS),
        )
    ))


def on_practice(db: Session, user: User, topic_id: str, today: date, now: datetime) -> dict | None:
    """Refreshes the stored rank after a quiz or card grade; returns a rank-up only for a tier never held before."""
    row = db.get(TopicRank, (user.id, topic_id))
    if window_answers(db, user.id, topic_id, now) < RATED_AFTER:
        if row is not None:
            # Practice stops further fading, but what already faded stays faded until a full re-rating.
            row.score = faded(row.score, idle_days(db, user, row.last_practice_on, today))
            row.last_practice_on = today
        return None
    score = topic_mastery(db, user.id, topic_id, now)[0]
    tier = tier_index(score)
    first = row is None
    if first:
        row = TopicRank(user_id=user.id, topic_id=topic_id, score=score, last_practice_on=today, best_tier=tier)
        db.add(row)
    else:
        row.score, row.last_practice_on = score, today
    if not first and tier <= row.best_tier:
        return None
    row.best_tier = tier
    return {"topic_id": topic_id, "topic_name": TOPICS_BY_ID[topic_id]["name"], "tier": TIERS[tier], "first_rating": first}


def _week_days(db: Session, user_id: str, start: date) -> list[int]:
    per_day = dict(db.execute(
        select(XpEvent.local_date, func.sum(XpEvent.amount))
        .where(XpEvent.user_id == user_id, XpEvent.local_date >= start, XpEvent.local_date < start + timedelta(days=7))
        .group_by(XpEvent.local_date)
    ).all())
    return [int(per_day.get(start + timedelta(days=i), 0)) for i in range(7)]


def _cumulative(days: list[int]) -> list[int]:
    out, total = [], 0
    for xp in days:
        total += xp
        out.append(total)
    return out


def race(db: Session, user: User, today: date) -> dict:
    """Cumulative XP Monday..Sunday on the student's own calendar; future days of this week are None."""
    start = today - timedelta(days=today.weekday())
    this = _cumulative(_week_days(db, user.id, start))
    last = _cumulative(_week_days(db, user.id, start - timedelta(days=7)))
    has_opponent = last[-1] >= RACE_MIN_OPPONENT_XP
    return {
        "this_week": [v if i <= today.weekday() else None for i, v in enumerate(this)],
        "last_week": last,
        "has_opponent": has_opponent,
        "beat_last_week": has_opponent and this[today.weekday()] > last[-1],
        "freeze_awarded": user.race_freeze_week == start,
    }


def maybe_award_race_freeze(db: Session, user: User, today: date) -> bool:
    """Once per week, passing last week's total (when there was one) grants a streak freeze up to the cap."""
    r = race(db, user, today)
    start = today - timedelta(days=today.weekday())
    if not r["beat_last_week"] or user.race_freeze_week == start or user.streak_freezes >= MAX_FREEZES:
        return False
    user.race_freeze_week = start
    user.streak_freezes += 1
    return True


def _backfill(db: Session, user: User, topic_id: str, mastery: int, now: datetime) -> TopicRank | None:
    """Rates history from before ranks existed, dated to the last quiz in the topic."""
    if window_answers(db, user.id, topic_id, now) < RATED_AFTER:
        return None
    last = db.scalar(select(func.max(QuizAttempt.created_at)).where(QuizAttempt.user_id == user.id, QuizAttempt.topic_id == topic_id))
    row = TopicRank(user_id=user.id, topic_id=topic_id, score=mastery, last_practice_on=clock.local_date(last, user.timezone),
                    best_tier=tier_index(mastery))
    db.add(row)
    try:
        db.commit()
    except IntegrityError:  # another request backfilled the same topic first
        db.rollback()
        return db.get(TopicRank, (user.id, topic_id))
    return row


def _topic_view(db: Session, user: User, topic_id: str, today: date, now: datetime) -> dict:
    mastery, concepts = topic_mastery(db, user.id, topic_id, now)
    focus = [c["concept"] for c in concepts if c["status"] == "focus"][:FOCUS_SHOWN]
    row = db.get(TopicRank, (user.id, topic_id)) or _backfill(db, user, topic_id, mastery, now)
    base = {"topic_id": topic_id, "answers": window_answers(db, user.id, topic_id, now), "answers_needed": RATED_AFTER, "focus": focus}
    if row is None:
        return base | {"rated": False, "score": None, "tier": None, "idle_days": None, "days_until_drop": None,
                       "next_tier": None, "points_to_next": None}
    idle = idle_days(db, user, row.last_practice_on, today)
    score = round(faded(row.score, idle))
    tier = tier_index(score)
    nxt = tier + 1 if tier + 1 < len(TIERS) else None
    return base | {
        "rated": True, "score": score, "tier": TIERS[tier], "idle_days": idle,
        "days_until_drop": days_until_drop(row.score, idle),
        "next_tier": TIERS[nxt] if nxt else None, "points_to_next": TIER_FLOORS[nxt] - score if nxt else None,
    }


def view(db: Session, user: User, now: datetime) -> dict:
    today = clock.local_date(now, user.timezone)
    topics = [_topic_view(db, user, t, today, now) for t in TOPIC_IDS]
    rated = [t["score"] for t in topics if t["rated"]]
    score = round(sum(rated) / len(rated)) if rated else None
    return {
        "overall": {"score": score, "tier": TIERS[tier_index(score)] if score is not None else None, "rated_topics": len(rated)},
        "topics": topics,
        "race": race(db, user, today),
    }


def most_urgent_drop(db: Session, user: User, today: date) -> dict | None:
    """The soonest tier loss within 2 days: topic, current and next-lower tier, days left and current score."""
    best = None
    for row in db.scalars(select(TopicRank).where(TopicRank.user_id == user.id)):
        idle = idle_days(db, user, row.last_practice_on, today)
        days = days_until_drop(row.score, idle)
        if days is not None and days <= 2 and (best is None or days < best["days"]):
            score = faded(row.score, idle)
            tier = tier_index(score)
            best = {"topic_id": row.topic_id, "current": TIERS[tier], "to": TIERS[tier - 1], "days": days, "score": round(score)}
    return best
