from datetime import date, datetime, timedelta

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from . import clock
from .models import User, Vacation

MAX_USES = 2
USE_WINDOW_DAYS = 183


def on_vacation(user: User, today: date) -> bool:
    return user.vacation_start is not None and user.vacation_start <= today <= user.vacation_end


def uses_in_window(db: Session, user_id: str, today: date) -> int:
    return int(db.scalar(
        select(func.count()).select_from(Vacation).where(
            Vacation.user_id == user_id, Vacation.start_date > today - timedelta(days=USE_WINDOW_DAYS)
        )
    ))


def excused_days(db: Session, user_id: str, last: date | None, today: date) -> int:
    """Days strictly between `last` and `today` covered by a vacation; they never count as missed."""
    if last is None or (today - last).days <= 1:
        return 0
    lo, hi = last + timedelta(days=1), today - timedelta(days=1)
    rows = db.execute(
        select(Vacation.start_date, Vacation.end_date).where(
            Vacation.user_id == user_id, Vacation.end_date >= lo, Vacation.start_date <= hi
        )
    ).all()
    days: set[date] = set()
    for start, end in rows:
        d = max(start, lo)
        while d <= min(end, hi):
            days.add(d)
            d += timedelta(days=1)
    return len(days)


def user_view(db: Session, user: User, now: datetime) -> dict:
    """User payload with vacation fields; dates are shown only while the vacation is still running."""
    today = clock.local_date(now, user.timezone)
    active = user.vacation_end is not None and user.vacation_end >= today
    return {
        "id": user.id,
        "name": user.name,
        "email": user.email,
        "timezone": user.timezone,
        "daily_goal_xp": user.daily_goal_xp,
        "reminder_hour": user.reminder_hour,
        "notify_streak": user.notify_streak,
        "notify_quiz_result": user.notify_quiz_result,
        "notify_weekly": user.notify_weekly,
        "vacation_start": user.vacation_start if active else None,
        "vacation_end": user.vacation_end if active else None,
        "vacation_uses_left": max(0, MAX_USES - uses_in_window(db, user.id, today)),
        "created_at": user.created_at,
    }
