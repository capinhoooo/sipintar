import difflib
import logging
import re
import uuid
from datetime import timedelta
from typing import Annotated

from fastapi import APIRouter, BackgroundTasks, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError

from .. import ai, clock, gamification, review
from ..config import get_settings
from ..deps import DB, CurrentAuth
from ..models import Lecture, Quiz, QuizAttempt, StudySource
from ..notifications import send_quiz_result
from ..ratelimit import enforce_ai_limit
from ..schemas import (
    AttemptDetailOut,
    AttemptOut,
    ExplainIn,
    ExplainOut,
    QuizCreateIn,
    QuizOut,
    QuizSubmitIn,
    SubmitOut,
)

router = APIRouter(prefix="/quizzes", tags=["quizzes"])
log = logging.getLogger("sipintar.quiz")

ALREADY_SUBMITTED = "Kuis ini sudah pernah dikumpulkan."
NOT_FOUND = "Kuis tidak ditemukan."
AI_DOWN = "Layanan AI sedang tidak tersedia. Coba lagi nanti."


def _pdf_material(src: StudySource, page_from: int, page_to: int, concepts: list[str], budget: int) -> str:
    pages = [(n, src.page_texts[n - 1]) for n in range(page_from, page_to + 1) if src.page_texts[n - 1].strip()]
    if concepts:
        # Pages mentioning a requested concept go first so they survive the budget cut.
        wanted = [c.casefold() for c in concepts]
        pages.sort(key=lambda p: not any(w in p[1].casefold() for w in wanted))
        chosen, used = [], 0
        for n, text in pages:
            if used + len(text) > budget and chosen:
                continue
            chosen.append((n, text[:budget]))
            used += len(text)
        pages = sorted(chosen)
    return ai.condense([f"[Halaman {n}]\n{text}" for n, text in pages], budget)


def _material(body: QuizCreateIn, user_id: str, db) -> tuple[str | None, list[str] | None]:
    src = body.source
    if src is None:
        return None, None
    budget = get_settings().ai_source_char_budget
    if src.type == "text":
        return src.text, None
    if src.type == "pdf":
        row = db.scalar(select(StudySource).where(
            StudySource.id == src.id, StudySource.user_id == user_id, StudySource.expires_at > clock.now()
        ))
        if row is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "Catatan tidak ditemukan atau sudah dihapus (disimpan 24 jam). Unggah ulang PDF-nya.")
        if src.page_to > len(row.page_texts):
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, f"Halaman di luar jangkauan. PDF ini punya {len(row.page_texts)} halaman.")
        material = _pdf_material(row, src.page_from, src.page_to, src.concepts, budget)
        if not material.strip():
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Halaman yang dipilih tidak berisi teks.")
        return material, src.concepts or None
    lecture = db.scalar(select(Lecture).where(Lecture.id == src.id, Lecture.user_id == user_id))
    if lecture is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Rekaman kuliah tidak ditemukan.")
    return ai.condense(lecture.transcript.split(". "), budget), None


def _canonical_concepts(questions: list[dict], known: list[str]) -> None:
    """Renames near-duplicate concepts to names the user already has, so exam mastery doesn't fragment."""
    for q in questions:
        c = q.get("concept")
        if not c:
            continue
        key = _concept_key(c)
        match = next((k for k in known if _concept_key(k) == key), None)
        if match is None:
            close = difflib.get_close_matches(key, [_concept_key(k) for k in known], n=1, cutoff=0.85)
            match = next((k for k in known if close and _concept_key(k) == close[0]), None)
        if match is not None:
            q["concept"] = match


def _concept_key(name: str) -> str:
    return re.sub(r"[^0-9a-z]+", "", name.casefold())


def _known_concepts(db, user_id: str, topic_id: str, limit: int = 30) -> list[str]:
    rows = db.scalars(
        select(Quiz.questions).where(Quiz.user_id == user_id, Quiz.topic_id == topic_id)
        .order_by(Quiz.created_at.desc()).limit(20)
    ).all()
    seen: dict[str, str] = {}
    for questions in rows:
        for q in questions or []:
            c = q.get("concept") if isinstance(q, dict) else None
            if isinstance(c, str) and c.strip():
                seen.setdefault(c.strip().casefold(), c.strip())
    return list(seen.values())[:limit]


@router.post("", response_model=QuizOut)
def create_quiz(body: QuizCreateIn, auth: CurrentAuth, db: DB):
    enforce_ai_limit("quiz", auth.user.id)
    focus = " ".join(body.focus.split()) if body.focus else None
    material, concepts = _material(body, auth.user.id, db)
    known = _known_concepts(db, auth.user.id, body.topic_id)
    # Release the pooled connection while waiting on Groq.
    db.commit()
    try:
        questions = ai.generate_quiz(body.topic_id, body.difficulty, body.count, focus, material=material, concepts=concepts)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, AI_DOWN)
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Soal kuis gagal dibuat. Coba lagi sebentar lagi.")
    _canonical_concepts(questions, known)

    quiz = Quiz(
        user_id=auth.user.id, topic_id=body.topic_id, difficulty=body.difficulty, question_count=body.count,
        focus=focus or None, questions=questions, created_at=clock.now(),
        source_type=body.source.type if body.source else None,
        source_ref=getattr(body.source, "id", None),
    )
    db.add(quiz)
    db.commit()
    log.info("quiz created", extra={
        "user_id": auth.user.id, "quiz_id": quiz.id, "topic_id": body.topic_id, "source": quiz.source_type,
    })
    return quiz


@router.post("/{quiz_id}/explain", response_model=ExplainOut)
def explain(quiz_id: str, body: ExplainIn, auth: CurrentAuth, db: DB):
    user = auth.user
    quiz = db.scalar(select(Quiz).where(Quiz.id == quiz_id, Quiz.user_id == user.id))
    if quiz is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, NOT_FOUND)
    if body.question_index >= quiz.question_count:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Nomor soal di luar jangkauan kuis ini.")
    q = quiz.questions[body.question_index]
    if body.chosen_index == q["answer_index"]:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Jawaban itu sudah benar, tidak ada yang perlu dijelaskan.")
    enforce_ai_limit("explain", user.id)

    now = clock.now()
    tomorrow = clock.local_date(now, user.timezone) + timedelta(days=1)
    review.add_cards(db, user.id, [review.quiz_question_card(quiz, q)], tomorrow, now)
    topic_id = quiz.topic_id
    db.commit()
    try:
        out = ai.explain_answer(topic_id, q, body.chosen_index)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, AI_DOWN)
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Penjelasan gagal dibuat. Coba lagi sebentar lagi.")
    log.info("answer explained", extra={"user_id": user.id, "quiz_id": quiz_id, "question_index": body.question_index})
    return out


@router.post("/{quiz_id}/submit", response_model=SubmitOut)
def submit_quiz(quiz_id: str, body: QuizSubmitIn, auth: CurrentAuth, db: DB, background: BackgroundTasks):
    user = auth.user
    quiz = db.scalar(select(Quiz).where(Quiz.id == quiz_id, Quiz.user_id == user.id))
    if quiz is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, NOT_FOUND)
    if db.scalar(select(QuizAttempt.id).where(QuizAttempt.quiz_id == quiz.id)):
        raise HTTPException(status.HTTP_409_CONFLICT, ALREADY_SUBMITTED)
    if len(body.answers) != quiz.question_count:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Jumlah jawaban harus sama dengan jumlah soal.")

    now = clock.now()
    correct = gamification.grade(quiz.questions, body.answers)
    total = quiz.question_count
    attempt = QuizAttempt(
        id=str(uuid.uuid4()), quiz_id=quiz.id, user_id=user.id, topic_id=quiz.topic_id, difficulty=quiz.difficulty,
        correct=correct, total=total, score=gamification.score_percent(correct, total), answers=body.answers, created_at=now,
    )
    db.add(attempt)
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status.HTTP_409_CONFLICT, ALREADY_SUBMITTED)

    xp = gamification.quiz_xp(correct, total, quiz.difficulty)
    reward = gamification.award(db, user.id, "quiz", quiz.topic_id, now, amount=xp, ref_id=attempt.id)
    today = clock.local_date(now, user.timezone)
    repaired_badges = gamification.advance_repair(db, user, today, now)
    if repaired_badges is not None:
        reward["streak_repaired"] = True
        reward["streak_current"] = user.streak_current
        reward["new_badges"] += repaired_badges
    wrong = [review.quiz_question_card(quiz, q) for q, a in zip(quiz.questions, body.answers) if a != q["answer_index"]]
    review.add_cards(db, user.id, wrong, today + timedelta(days=1), now)
    db.commit()

    if user.notify_quiz_result:
        background.add_task(send_quiz_result, attempt.id, xp)
    log.info("quiz submitted", extra={"user_id": user.id, "quiz_id": quiz.id, "score": attempt.score, "xp": xp})
    return {"attempt": attempt, "reward": reward}


@router.get("/attempts", response_model=list[AttemptOut])
def list_attempts(
    auth: CurrentAuth, db: DB,
    limit: Annotated[int, Query(ge=1, le=200)] = 100,
    offset: Annotated[int, Query(ge=0)] = 0,
):
    return db.scalars(
        select(QuizAttempt).where(QuizAttempt.user_id == auth.user.id)
        .order_by(QuizAttempt.created_at.desc(), QuizAttempt.id).limit(limit).offset(offset)
    ).all()


@router.get("/attempts/{attempt_id}", response_model=AttemptDetailOut)
def get_attempt(attempt_id: str, auth: CurrentAuth, db: DB):
    attempt = db.scalar(select(QuizAttempt).where(QuizAttempt.id == attempt_id, QuizAttempt.user_id == auth.user.id))
    if attempt is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Riwayat kuis tidak ditemukan.")
    return {"attempt": attempt, "quiz": attempt.quiz, "answers": attempt.answers}
