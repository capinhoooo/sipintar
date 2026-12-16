import logging
from datetime import timedelta

from fastapi import APIRouter, HTTPException, Response, status
from sqlalchemy import select

from .. import clock, gamification, notifications, rank, review
from ..deps import DB, CurrentAuth
from ..leaderboard import leaderboard
from ..models import Vacation
from ..schemas import LeaderboardOut, MePatchIn, NotificationListOut, PhoneNotificationOut, ProgressOut, RankOut, StreakRepairOut, UserOut, VacationIn
from ..vacation import MAX_USES, on_vacation, user_view, uses_in_window

router = APIRouter(tags=["me"])
log = logging.getLogger("sipintar.me")


@router.get("/me", response_model=UserOut)
def get_me(auth: CurrentAuth, db: DB):
    return user_view(db, auth.user, clock.now())


@router.patch("/me", response_model=UserOut)
def patch_me(body: MePatchIn, auth: CurrentAuth, db: DB):
    for field, value in body.model_dump(exclude_unset=True).items():
        setattr(auth.user, field, value)
    db.commit()
    return user_view(db, auth.user, clock.now())


@router.delete("/me", status_code=status.HTTP_204_NO_CONTENT)
def delete_me(auth: CurrentAuth, db: DB):
    user_id = auth.user.id
    db.delete(auth.user)
    db.commit()
    log.info("user deleted", extra={"user_id": user_id})
    return Response(status_code=status.HTTP_204_NO_CONTENT)


def _checked_user(auth, db):
    """Records a streak break first, so a repair offer appears as soon as the app opens."""
    now = clock.now()
    user = auth.user
    today = clock.local_date(now, user.timezone)
    last = user.last_active_date
    # Lock only when a break is possible; vacation days can only shrink the gap further.
    if last is not None and user.streak_current > 0 and (today - last).days - 1 > user.streak_freezes:
        user = gamification.lock_user(db, user.id)
        gamification.check_streak_break(db, user, today)
        db.commit()
    return user, now


@router.get("/me/progress", response_model=ProgressOut)
def get_progress(auth: CurrentAuth, db: DB):
    user, now = _checked_user(auth, db)
    return gamification.progress(db, user, now)


@router.get("/me/streak-repair", response_model=StreakRepairOut)
def get_streak_repair(auth: CurrentAuth, db: DB):
    user, now = _checked_user(auth, db)
    return gamification.repair_view(user, now)


@router.get("/me/rank", response_model=RankOut)
def get_rank(auth: CurrentAuth, db: DB):
    user, now = _checked_user(auth, db)
    return rank.view(db, user, now)


@router.get("/me/notifications", response_model=NotificationListOut)
def get_notifications(auth: CurrentAuth, db: DB):
    """Today's reminders as phone notifications; the app calls this at the reminder hour. Never sends email."""
    user, now = _checked_user(auth, db)
    today = clock.local_date(now, user.timezone)
    items = [
        PhoneNotificationOut(key=r.key, kind=r.kind, title=r.title, body=r.body, deep_link=r.deep_link)
        for r in notifications.due_reminders(db, user, today, now)
    ]
    return NotificationListOut(items=items)


@router.post("/me/vacation", response_model=UserOut)
def start_vacation(body: VacationIn, auth: CurrentAuth, db: DB):
    now = clock.now()
    user = gamification.lock_user(db, auth.user.id)
    today = clock.local_date(now, user.timezone)
    if on_vacation(user, today):
        raise HTTPException(status.HTTP_409_CONFLICT, "Mode Libur sedang aktif.")
    if uses_in_window(db, user.id, today) >= MAX_USES:
        raise HTTPException(status.HTTP_409_CONFLICT, "Mode Libur hanya bisa dipakai 2 kali dalam 6 bulan. Kuota kamu sudah habis.")
    # A streak that already broke stays broken; vacation only protects days from now on.
    gamification.check_streak_break(db, user, today)
    end = today + timedelta(days=body.days - 1)
    db.add(Vacation(user_id=user.id, start_date=today, end_date=end, created_at=now))
    user.vacation_start, user.vacation_end = today, end
    review.shift_due_dates(db, user.id, body.days)
    db.commit()
    log.info("vacation started", extra={"user_id": user.id, "days": body.days})
    return user_view(db, user, now)


@router.delete("/me/vacation", response_model=UserOut)
def end_vacation(auth: CurrentAuth, db: DB):
    now = clock.now()
    user = gamification.lock_user(db, auth.user.id)
    today = clock.local_date(now, user.timezone)
    if not on_vacation(user, today):
        raise HTTPException(status.HTTP_409_CONFLICT, "Mode Libur sedang tidak aktif.")
    vac = db.scalar(
        select(Vacation).where(Vacation.user_id == user.id, Vacation.start_date == user.vacation_start).with_for_update()
    )
    # Today becomes a normal day again: the vacation's last day is yesterday.
    new_end = today - timedelta(days=1)
    unused = (user.vacation_end - new_end).days
    if new_end < user.vacation_start:
        # Cancelled on its first day: it excused nothing, so it does not use up quota.
        if vac is not None:
            db.delete(vac)
        user.vacation_start, user.vacation_end = None, None
    else:
        if vac is not None:
            vac.end_date = new_end
        user.vacation_end = new_end
    review.shift_due_dates(db, user.id, -unused, floor=today)
    db.commit()
    log.info("vacation ended", extra={"user_id": user.id, "unused_days": unused})
    return user_view(db, user, now)


@router.get("/leaderboard", response_model=LeaderboardOut)
def get_leaderboard(auth: CurrentAuth, db: DB):
    return leaderboard(db, auth.user, clock.now())
