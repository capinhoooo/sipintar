from datetime import date, datetime, timedelta

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from . import clock
from .models import User, XpEvent
from .vacation import on_vacation

LEADERBOARD_TZ = "Asia/Jakarta"
TOP_N = 20


def week_start(now: datetime) -> date:
    today = clock.local_date(now, LEADERBOARD_TZ)
    return today - timedelta(days=today.weekday())


def _weekly_totals(start: date):
    begin, _ = clock.local_day_bounds_utc(start, LEADERBOARD_TZ)
    end = begin + timedelta(days=7)
    return (
        select(XpEvent.user_id.label("user_id"), func.sum(XpEvent.amount).label("xp"))
        .where(XpEvent.created_at >= begin, XpEvent.created_at < end, XpEvent.amount > 0)
        .group_by(XpEvent.user_id)
        .subquery()
    )


def rank_of(db: Session, user_id: str, start: date) -> tuple[int | None, int]:
    """Competition rank (ties share a rank). None when the user has no XP this week."""
    totals = _weekly_totals(start)
    mine = int(db.scalar(select(totals.c.xp).where(totals.c.user_id == user_id)) or 0)
    if mine == 0:
        return None, 0
    ahead = db.scalar(select(func.count()).select_from(totals).where(totals.c.xp > mine))
    return int(ahead) + 1, mine


def leaderboard(db: Session, me: User, now: datetime) -> dict:
    start = week_start(now)
    totals = _weekly_totals(start)
    rows = db.execute(
        select(User, totals.c.xp)
        .join(totals, totals.c.user_id == User.id)
        .order_by(totals.c.xp.desc(), User.name, User.id)
        .limit(TOP_N)
    ).all()

    entries, rank, prev_xp = [], 0, None
    for i, (user, xp) in enumerate(rows, start=1):
        if xp != prev_xp:
            rank, prev_xp = i, xp
        entries.append({
            "rank": rank, "name": user.name, "xp": int(xp), "is_me": user.id == me.id,
            "on_vacation": on_vacation(user, clock.local_date(now, user.timezone)),
        })

    my_rank, my_xp = rank_of(db, me.id, start)
    return {"week_start": start.isoformat(), "entries": entries, "me": {"rank": my_rank, "xp": my_xp}}
