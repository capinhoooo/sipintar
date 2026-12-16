import hashlib
import uuid
from datetime import date, datetime, timedelta

from sqlalchemy import select, update
from sqlalchemy.dialects.mysql import insert as mysql_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import Session

from .gamification import round_half_up
from .models import Exam, ReviewCard

GRADES = ("again", "hard", "good", "easy")
FIRST_INTERVALS = {"again": 1, "hard": 2, "good": 4, "easy": 8}
EASE_DELTA = {"again": -0.2, "hard": -0.15, "good": 0.0, "easy": 0.15}
MIN_EASE = 1.3
MAX_INTERVAL = 365


def front_hash(front: str) -> str:
    return hashlib.sha256(front.encode()).hexdigest()


def next_interval(reps: int, interval: int, ease: float, grade: str, cap: int | None = None) -> int:
    """Simplified SM-2. First review uses fixed steps; later ones scale the previous interval by ease."""
    if reps == 0:
        days = FIRST_INTERVALS[grade]
    elif grade == "again":
        days = 1
    elif grade == "hard":
        days = max(2, round_half_up(interval * 1.2))
    elif grade == "good":
        days = max(4, round_half_up(interval * ease))
    else:
        days = max(8, round_half_up(interval * ease * 1.3))
    days = min(days, MAX_INTERVAL)
    return min(days, cap) if cap is not None else days


def apply_grade(card: ReviewCard, grade: str, today: date, now: datetime, cap: int | None) -> None:
    card.interval_days = next_interval(card.reps, card.interval_days, card.ease, grade, cap)
    if card.reps > 0:
        card.ease = max(MIN_EASE, round(card.ease + EASE_DELTA[grade], 2))
        if grade == "again":
            card.lapses += 1
    card.reps += 1
    card.last_grade = grade
    card.last_reviewed_at = now
    card.due_date = today + timedelta(days=card.interval_days)


def exam_caps(db: Session, user_id: str, today: date) -> dict[str, int]:
    """Max interval per topic so every card comes up at least once more before that topic's next exam."""
    caps: dict[str, int] = {}
    for topic_id, exam_date in db.execute(
        select(Exam.topic_id, Exam.exam_date).where(Exam.user_id == user_id, Exam.exam_date >= today).order_by(Exam.exam_date)
    ):
        caps.setdefault(topic_id, max(1, (exam_date - today).days // 2))
    return caps


def card_view(card: ReviewCard, cap: int | None) -> dict:
    return {
        "id": card.id,
        "topic_id": card.topic_id,
        "concept": card.concept,
        "source": card.source,
        "front": card.front,
        "back": card.back,
        "options": card.options,
        "answer_index": card.answer_index,
        "interval_days": card.interval_days,
        "reps": card.reps,
        "due_date": card.due_date,
        "preview": {g: next_interval(card.reps, card.interval_days, card.ease, g, cap) for g in GRADES},
    }


def add_cards(db: Session, user_id: str, cards: list[dict], due: date, now: datetime) -> int:
    """Inserts cards, skipping ones that already exist for the same source and front. Returns how many were new.
    Each dict needs topic_id, concept, source, source_ref, front, back, options, answer_index."""
    if not cards:
        return 0
    rows, seen = [], set()
    for c in cards:
        h = front_hash(c["front"])
        key = (c["source"], c["source_ref"], h)
        if key in seen:
            continue
        seen.add(key)
        rows.append({
            **c, "id": str(uuid.uuid4()), "user_id": user_id, "front_hash": h, "ease": 2.5, "interval_days": 0, "reps": 0,
            "lapses": 0, "due_date": due, "created_at": now,
        })
    existing = set(db.execute(
        select(ReviewCard.source, ReviewCard.source_ref, ReviewCard.front_hash).where(
            ReviewCard.user_id == user_id, ReviewCard.front_hash.in_([r["front_hash"] for r in rows])
        )
    ).tuples())
    new = [r for r in rows if (r["source"], r["source_ref"], r["front_hash"]) not in existing]
    if not new:
        return 0
    # Ignore-on-conflict keeps a concurrent duplicate insert from failing the caller's transaction.
    if db.get_bind().dialect.name == "mysql":
        stmt = mysql_insert(ReviewCard)
        stmt = stmt.on_duplicate_key_update(front_hash=stmt.table.c.front_hash)
    else:
        stmt = sqlite_insert(ReviewCard).on_conflict_do_nothing()
    db.execute(stmt, new)
    return len(new)


def quiz_question_card(quiz, q: dict) -> dict:
    right = q["options"][q["answer_index"]]
    return {
        "topic_id": quiz.topic_id, "concept": q.get("concept"), "source": "quiz", "source_ref": quiz.id,
        "front": q["question"], "back": f"{right}\n\n{q['explanation']}", "options": q["options"],
        "answer_index": q["answer_index"],
    }


def shift_due_dates(db: Session, user_id: str, days: int, floor: date | None = None) -> None:
    """Moves every card of the user by `days` (negative pulls them back, never before `floor`)."""
    if days == 0:
        return
    cards = db.execute(select(ReviewCard.id, ReviewCard.due_date).where(ReviewCard.user_id == user_id)).all()
    if not cards:
        return
    updates = []
    for card_id, due in cards:
        new_due = due + timedelta(days=days)
        if floor is not None:
            new_due = max(new_due, floor)
        updates.append({"id": card_id, "due_date": new_due})
    db.execute(update(ReviewCard), updates)
