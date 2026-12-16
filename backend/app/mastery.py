import math
from datetime import date, datetime, timedelta

from sqlalchemy import case, func, select
from sqlalchemy.orm import Session

from .models import Exam, Quiz, QuizAttempt, ReviewCard, StudySource

WINDOW_DAYS = 30
HALF_LIFE_DAYS = 10
QUIZ_WEIGHT, CARD_WEIGHT = 0.7, 0.3
FOCUS_BELOW = 50
MAX_CONCEPTS = 12
PROJECTION_FACTOR = {"santai": 0.35, "normal": 0.6, "ngebut": 0.85}
CARD_LOAD_FACTOR = {"santai": 0.8, "normal": 1.0, "ngebut": 1.3}
QUIZZES_PER_DAY = {"santai": 1, "normal": 1, "ngebut": 2}
# Retention implied by the latest grade of a reviewed card.
GRADE_RETENTION = {"again": 0.0, "hard": 0.6, "good": 0.9, "easy": 1.0}


class _Score:
    def __init__(self):
        self.weight = 0.0
        self.correct = 0.0
        self.cards: list[float] = []

    def value(self) -> float | None:
        quiz = self.correct / self.weight if self.weight else None
        card = sum(self.cards) / len(self.cards) if self.cards else None
        if quiz is not None and card is not None:
            return QUIZ_WEIGHT * quiz + CARD_WEIGHT * card
        return quiz if quiz is not None else card


def _key(concept: str) -> str:
    return " ".join(concept.split()).casefold()


def topic_mastery(db: Session, user_id: str, topic_id: str, now: datetime) -> tuple[int, list[dict]]:
    """Recency-weighted correct ratio over the last 30 days blended with review-card retention, overall and per concept."""
    since = now - timedelta(days=WINDOW_DAYS)
    names: dict[str, str] = {}
    scores: dict[str, _Score] = {}
    overall = _Score()

    def note(concept) -> str | None:
        if not isinstance(concept, str) or not concept.strip():
            return None
        k = _key(concept)
        names.setdefault(k, " ".join(concept.split()))
        scores.setdefault(k, _Score())
        return k

    attempts = db.execute(
        select(QuizAttempt.created_at, QuizAttempt.answers, Quiz.questions)
        .join(Quiz, Quiz.id == QuizAttempt.quiz_id)
        .where(QuizAttempt.user_id == user_id, QuizAttempt.topic_id == topic_id, QuizAttempt.created_at >= since)
    ).all()
    for created_at, answers, questions in attempts:
        w = 0.5 ** (max(0.0, (now - created_at).total_seconds() / 86400) / HALF_LIFE_DAYS)
        for q, a in zip(questions, answers):
            hit = w if a == q["answer_index"] else 0.0
            overall.weight += w
            overall.correct += hit
            if (k := note(q.get("concept"))) is not None:
                scores[k].weight += w
                scores[k].correct += hit

    for concept, last_grade in db.execute(
        select(ReviewCard.concept, ReviewCard.last_grade).where(ReviewCard.user_id == user_id, ReviewCard.topic_id == topic_id)
    ):
        k = note(concept)
        if last_grade in GRADE_RETENTION:
            overall.cards.append(GRADE_RETENTION[last_grade])
            if k is not None:
                scores[k].cards.append(GRADE_RETENTION[last_grade])

    # Concepts the student has seen but not practiced yet show up as "new".
    for (questions,) in db.execute(
        select(Quiz.questions).where(Quiz.user_id == user_id, Quiz.topic_id == topic_id, Quiz.created_at >= since)
    ):
        for q in questions:
            note(q.get("concept"))
    for (concepts,) in db.execute(
        select(StudySource.concepts).where(
            StudySource.user_id == user_id, StudySource.topic_id == topic_id, StudySource.expires_at > now
        )
    ):
        for c in concepts:
            note(c)

    concepts = []
    for k, sc in scores.items():
        v = sc.value()
        if v is None:
            concepts.append({"concept": names[k], "mastery": 0, "status": "new"})
        else:
            m = round(100 * v)
            concepts.append({"concept": names[k], "mastery": m, "status": "focus" if m < FOCUS_BELOW else "ok"})
    order = {"focus": 0, "ok": 1, "new": 2}
    concepts.sort(key=lambda c: (order[c["status"]], c["mastery"], c["concept"].casefold()))
    v = overall.value()
    return (round(100 * v) if v is not None else 0), concepts[:MAX_CONCEPTS]


def projection(mastery: int, days_left: int) -> dict:
    """Labeled estimate of mastery on exam day per intensity."""
    ramp = min(1.0, max(0, days_left) / 14)
    return {
        k: max(mastery, min(99, round(mastery + (100 - mastery) * f * ramp)))
        for k, f in PROJECTION_FACTOR.items()
    }


def plan_today(db: Session, user_id: str, exam: Exam, today: date, concepts: list[dict]) -> dict:
    due_today, load = db.execute(
        select(
            func.coalesce(func.sum(case((ReviewCard.due_date <= today, 1), else_=0)), 0),
            func.count(),
        ).where(ReviewCard.user_id == user_id, ReviewCard.topic_id == exam.topic_id, ReviewCard.due_date <= exam.exam_date)
    ).one()
    due_today, load = int(due_today), int(load)
    days = max(1, (exam.exam_date - today).days)
    cards = 0
    if load:
        cards = min(load, max(due_today, math.ceil(load / days * CARD_LOAD_FACTOR[exam.intensity])))
    quizzes = QUIZZES_PER_DAY[exam.intensity]
    quiz_concept = next(
        (c["concept"] for status in ("focus", "new", "ok") for c in concepts if c["status"] == status), None
    )
    return {"cards": cards, "minutes": round(cards * 0.75 + 5 * quizzes), "quiz_concept": quiz_concept}


def exam_view(db: Session, user_id: str, exam: Exam, today: date, now: datetime) -> dict:
    days_left = (exam.exam_date - today).days
    mastery, concepts = topic_mastery(db, user_id, exam.topic_id, now)
    return {
        "id": exam.id,
        "topic_id": exam.topic_id,
        "title": exam.title,
        "exam_date": exam.exam_date,
        "days_left": days_left,
        "intensity": exam.intensity,
        "mastery": mastery,
        "concepts": concepts,
        "projected": projection(mastery, days_left),
        "plan_today": plan_today(db, user_id, exam, today, concepts),
    }
