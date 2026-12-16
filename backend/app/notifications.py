import logging
from collections.abc import Callable
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

from sqlalchemy import func, or_, select

from . import clock, email_templates as tpl, rank as personal_rank
from .catalog import TOPICS_BY_ID
from .config import get_settings
from .db import SessionLocal
from .emailer import deliver
from .gamification import check_streak_break, repair_available, streak_state
from .leaderboard import LEADERBOARD_TZ, rank_of, week_start
from .models import QuizAttempt, ReviewCard, User, XpEvent
from .security import make_unsubscribe_token
from .vacation import on_vacation

log = logging.getLogger("sipintar.notifications")
SUNDAY = 6
BATCH = 500


def unsubscribe_url(user_id: str, category: str) -> str:
    base = get_settings().public_base_url.rstrip("/")
    return f"{base}/email/unsubscribe?token={make_unsubscribe_token(user_id, category)}"


def send_otp(user_id: str, to: str, name: str, code_id: str, code: str) -> None:
    deliver(user_id, to, "otp", f"otp:{code_id}", lambda: tpl.otp_email(name, code))


def send_quiz_result(attempt_id: str, xp: int) -> None:
    with SessionLocal() as db:
        attempt = db.get(QuizAttempt, attempt_id)
        if attempt is None:
            return
        user = db.get(User, attempt.user_id)
        if not user.notify_quiz_result or on_vacation(user, clock.local_date(attempt.created_at, user.timezone)):
            return
        quiz = attempt.quiz
        url = unsubscribe_url(user.id, "quiz_result")
        email = tpl.quiz_result_email(
            user.name, attempt.topic_id, attempt.difficulty, attempt.correct, attempt.total, attempt.score, xp,
            quiz.questions, attempt.answers, url,
        )
        to, uid = user.email, user.id
    deliver(uid, to, "quiz_result", f"quiz_result:{attempt_id}", lambda: email, url)


def _weekly_stats(db, user: User, now: datetime) -> tuple[int, list[int], int, int | None]:
    """Week total XP, XP per day Monday..Sunday, quizzes and leaderboard rank, on the leaderboard's calendar."""
    start = week_start(now)
    begin, _ = clock.local_day_bounds_utc(start, LEADERBOARD_TZ)
    end = begin + timedelta(days=7)
    days = []
    for i in range(7):
        lo, hi = clock.local_day_bounds_utc(start + timedelta(days=i), LEADERBOARD_TZ)
        days.append(int(db.scalar(
            select(func.coalesce(func.sum(XpEvent.amount), 0)).where(
                XpEvent.user_id == user.id, XpEvent.created_at >= lo, XpEvent.created_at < hi
            )
        )))
    xp = sum(days)
    quizzes = db.scalar(
        select(func.count()).select_from(QuizAttempt).where(
            QuizAttempt.user_id == user.id, QuizAttempt.created_at >= begin, QuizAttempt.created_at < end
        )
    )
    rank, _ = rank_of(db, user.id, start)
    return xp, days, int(quizzes), rank


def run_reminders(now: datetime | None = None) -> int:
    """Scheduler tick. Sends streak reminders and Sunday recaps to users whose local hour is their reminder_hour."""
    now = now or clock.now()
    sent, last_id = 0, ""
    while True:
        with SessionLocal() as db:
            batch = db.scalars(
                select(User)
                .where(
                    User.id > last_id,
                    User.verified_at.is_not(None),
                    or_(User.notify_streak.is_(True), User.notify_weekly.is_(True)),
                )
                .order_by(User.id)
                .limit(BATCH)
            ).all()
            for user in batch:
                try:
                    sent += _remind_user(db, user, now)
                except Exception:
                    log.exception("reminder failed", extra={"user_id": user.id})
        if len(batch) < BATCH:
            break
        last_id = batch[-1].id
    if sent:
        log.info("reminders sent", extra={"count": sent})
    return sent


@dataclass(frozen=True)
class Reminder:
    """One reminder due today: sent as an email by the scheduler and shown as a phone notification by the app."""

    kind: str
    key: str
    category: str
    title: str
    body: str
    email: Callable[[str], tpl.Email]
    deep_link: str | None = None


def due_reminders(db, user: User, today: date, now: datetime) -> list[Reminder]:
    if on_vacation(user, today):
        if not (user.notify_streak and user.vacation_end - timedelta(days=1) == today):
            return []
        back_on = user.vacation_end + timedelta(days=1)
        streak = streak_state(db, user, today)[0]
        return [Reminder(
            "vacation_end", f"vacation_end:{user.id}:{user.vacation_end.isoformat()}", "streak",
            "Besok hari terakhir Mode Libur", f"Mulai {tpl.format_date_id(back_on)}, streak kembali dihitung.",
            lambda url: tpl.vacation_ending_email(user.name, back_on, streak, url),
        )]

    out: list[Reminder] = []
    streak, freezes = streak_state(db, user, today)
    if user.notify_streak and repair_available(user, today):
        lost = user.streak_lost_value
        out.append(Reminder(
            "streak_repair", f"streak_repair:{user.id}:{today.isoformat()}", "streak",
            f"Streak {lost} harimu bisa dipulihkan", "Selesaikan 2 kuis hari ini sebelum tengah malam.",
            lambda url: tpl.streak_repair_email(user.name, lost, url), tpl.REPAIR_DEEP_LINK,
        ))
    elif user.notify_streak and user.last_active_date != today:
        due = int(db.scalar(
            select(func.count()).select_from(ReviewCard).where(ReviewCard.user_id == user.id, ReviewCard.due_date <= today)
        ))
        if streak == 0:
            title, body = "Sudah sempat belajar hari ini?", "Satu pertanyaan atau satu kuis singkat cukup untuk memulai streak baru."
        else:
            title, body = f"Jangan putus streak {streak} hari kamu", "Hari ini belum ada XP. Satu kuis singkat cukup untuk menjaganya."
        if due:
            body += f" Ada {due} kartu menunggu diulang."
        out.append(Reminder(
            "streak", f"streak:{user.id}:{today.isoformat()}", "streak", title, body,
            lambda url: tpl.streak_reminder_email(user.name, streak, freezes, user.daily_goal_xp, url, due_cards=due),
        ))

    if user.notify_weekly and today.weekday() == SUNDAY:
        week_xp, days, quizzes, rank = _weekly_stats(db, user, now)
        body = f"{week_xp} XP, streak {streak} hari, {quizzes} kuis." + (f" Peringkat {rank} minggu ini." if rank else "")
        out.append(Reminder(
            "weekly", f"weekly:{user.id}:{today.isoformat()}", "weekly", "Rekap belajarmu minggu ini", body,
            lambda url: tpl.weekly_recap_email(user.name, week_xp, streak, quizzes, rank, url, days=days),
        ))

    # Sent even on study days: studying one topic does not stop another from fading.
    if user.notify_streak and (drop := personal_rank.most_urgent_drop(db, user, today)):
        out.append(_rank_drop(user, drop, today))
    return out


def _rank_drop(user: User, drop: dict, today: date) -> Reminder:
    topic = TOPICS_BY_ID[drop["topic_id"]]["name"]
    current, to, days_left, score = drop["current"], drop["to"], drop["days"], drop["score"]
    when = "besok" if days_left == 1 else f"dalam {days_left} hari"
    drop_on = today + timedelta(days=days_left)
    return Reminder(
        "rank_drop", f"rank_drop:{user.id}:{drop['topic_id']}:{drop_on.isoformat()}", "streak",
        f"Pangkat {topic} turun ke {to} {when}", f"Satu kuis {topic} cukup untuk menahan pangkat {current} kamu.",
        lambda url: tpl.rank_drop_email(user.name, topic, current, to, days_left, score, url),
    )



def _remind_user(db, user: User, now: datetime) -> int:
    local = now.astimezone(ZoneInfo(user.timezone))
    if local.hour != user.reminder_hour:
        return 0
    today = local.date()
    # Fresh locked copy: a concurrent XP award must not be overwritten by the break check.
    user = db.execute(
        select(User).where(User.id == user.id).with_for_update().execution_options(populate_existing=True)
    ).scalar_one()
    check_streak_break(db, user, today)
    db.commit()

    sent = 0
    for r in due_reminders(db, user, today, now):
        url = unsubscribe_url(user.id, r.category)
        email = r.email(url)
        sent += deliver(user.id, user.email, r.kind, r.key, lambda: email, url)
    return sent
