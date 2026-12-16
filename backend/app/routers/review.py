import logging
from datetime import timedelta
from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, status
from sqlalchemy import case, func, select

from .. import clock, gamification, review
from ..deps import DB, CurrentAuth
from ..models import Lecture, ReviewCard
from ..schemas import GradeIn, GradeOut, ReviewCardOut, ReviewSummaryOut, SaveCardsIn, SaveCardsOut

router = APIRouter(prefix="/review", tags=["review"])
log = logging.getLogger("sipintar.review")

FORECAST_DAYS = 7


@router.get("/summary", response_model=ReviewSummaryOut)
def summary(auth: CurrentAuth, db: DB):
    user = auth.user
    today = clock.local_date(clock.now(), user.timezone)
    last = today + timedelta(days=FORECAST_DAYS - 1)
    # Overdue cards count toward today.
    per_day = dict(db.execute(
        select(ReviewCard.due_date, func.count())
        .where(ReviewCard.user_id == user.id, ReviewCard.due_date <= last)
        .group_by(ReviewCard.due_date)
    ).all())
    forecast = []
    for i in range(FORECAST_DAYS):
        d = today + timedelta(days=i)
        count = sum(n for due, n in per_day.items() if due <= today) if i == 0 else per_day.get(d, 0)
        forecast.append({"date": d, "count": int(count)})

    topics = [
        {"topic_id": t, "due": int(due), "total": int(total)}
        for t, due, total in db.execute(
            select(ReviewCard.topic_id, func.sum(case((ReviewCard.due_date <= today, 1), else_=0)), func.count())
            .where(ReviewCard.user_id == user.id)
            .group_by(ReviewCard.topic_id)
            .order_by(ReviewCard.topic_id)
        ).all()
    ]
    return {
        "due_today": forecast[0]["count"],
        "total": sum(t["total"] for t in topics),
        "forecast": forecast,
        "topics": topics,
    }


@router.get("/due", response_model=list[ReviewCardOut])
def due(auth: CurrentAuth, db: DB, limit: Annotated[int, Query(ge=1, le=100)] = 20):
    user = auth.user
    today = clock.local_date(clock.now(), user.timezone)
    cards = db.scalars(
        select(ReviewCard).where(ReviewCard.user_id == user.id, ReviewCard.due_date <= today)
        .order_by(ReviewCard.due_date, ReviewCard.created_at, ReviewCard.id).limit(limit)
    ).all()
    caps = review.exam_caps(db, user.id, today)
    return [review.card_view(c, caps.get(c.topic_id)) for c in cards]


@router.post("/cards/{card_id}/grade", response_model=GradeOut)
def grade(card_id: str, body: GradeIn, auth: CurrentAuth, db: DB):
    user = auth.user
    card = db.scalar(select(ReviewCard).where(ReviewCard.id == card_id, ReviewCard.user_id == user.id).with_for_update())
    if card is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Kartu tidak ditemukan.")
    now = clock.now()
    today = clock.local_date(now, user.timezone)
    # Only due cards can be graded, which also stops XP farming on the same card.
    if card.due_date > today:
        raise HTTPException(status.HTTP_409_CONFLICT, "Kartu ini belum jatuh tempo.")
    cap = review.exam_caps(db, user.id, today).get(card.topic_id)
    review.apply_grade(card, body.grade, today, now, cap)
    reward = gamification.award(db, user.id, "review", card.topic_id, now, amount=gamification.REVIEW_XP, ref_id=card.id)
    db.commit()
    log.info("card graded", extra={"user_id": user.id, "card_id": card.id, "grade": body.grade, "interval": card.interval_days})
    return {"card": review.card_view(card, cap), "next_due": card.due_date, "interval_days": card.interval_days, "reward": reward}


@router.post("/cards", response_model=SaveCardsOut)
def save_cards(body: SaveCardsIn, auth: CurrentAuth, db: DB):
    user = auth.user
    lecture = db.scalar(select(Lecture).where(Lecture.id == body.source_ref, Lecture.user_id == user.id))
    if lecture is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Rekaman kuliah tidak ditemukan.")
    now = clock.now()
    cards = [
        {
            "topic_id": lecture.topic_id, "concept": f.get("concept"), "source": "lecture", "source_ref": lecture.id,
            "front": f["front"], "back": f["back"], "options": None, "answer_index": None,
        }
        for f in lecture.flashcards
    ]
    # Fresh material: first retrieval today, then the normal schedule.
    added = review.add_cards(db, user.id, cards, clock.local_date(now, user.timezone), now)
    db.commit()
    log.info("lecture cards saved", extra={"user_id": user.id, "lecture_id": lecture.id, "added": added})
    return {"added": added}
