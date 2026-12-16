import logging
import uuid
from datetime import date, timedelta

from fastapi import APIRouter, HTTPException, Response, status
from sqlalchemy import select

from .. import clock, gamification
from ..deps import DB, CurrentAuth
from ..mastery import exam_view
from ..models import Exam
from ..schemas import ExamCreateIn, ExamOut, ExamPatchIn

router = APIRouter(prefix="/exams", tags=["exams"])
log = logging.getLogger("sipintar.exams")

MAX_DAYS_AHEAD = 365
NOT_FOUND = "Ujian tidak ditemukan."


def _check_date(exam_date: date, today: date) -> None:
    if exam_date < today:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Tanggal ujian tidak boleh sebelum hari ini.")
    if exam_date > today + timedelta(days=MAX_DAYS_AHEAD):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Tanggal ujian maksimal satu tahun dari sekarang.")


def _active_for_topic(db, user_id: str, topic_id: str, today: date, exclude: str | None = None) -> bool:
    stmt = select(Exam.id).where(Exam.user_id == user_id, Exam.topic_id == topic_id, Exam.exam_date >= today)
    if exclude:
        stmt = stmt.where(Exam.id != exclude)
    return db.scalar(stmt.limit(1)) is not None


def _owned(db, exam_id: str, user_id: str) -> Exam:
    exam = db.scalar(select(Exam).where(Exam.id == exam_id, Exam.user_id == user_id))
    if exam is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, NOT_FOUND)
    return exam


@router.get("", response_model=list[ExamOut])
def list_exams(auth: CurrentAuth, db: DB):
    now = clock.now()
    today = clock.local_date(now, auth.user.timezone)
    exams = db.scalars(
        select(Exam).where(Exam.user_id == auth.user.id, Exam.exam_date >= today).order_by(Exam.exam_date, Exam.created_at)
    ).all()
    return [exam_view(db, auth.user.id, e, today, now) for e in exams]


@router.post("", response_model=ExamOut)
def create_exam(body: ExamCreateIn, auth: CurrentAuth, db: DB):
    now = clock.now()
    # Lock serializes the one-active-exam-per-topic check against concurrent creates.
    user = gamification.lock_user(db, auth.user.id)
    today = clock.local_date(now, user.timezone)
    _check_date(body.exam_date, today)
    if _active_for_topic(db, user.id, body.topic_id, today):
        raise HTTPException(status.HTTP_409_CONFLICT, "Topik ini sudah punya ujian yang akan datang. Ubah atau hapus dulu ujian itu.")
    exam = Exam(
        id=str(uuid.uuid4()), user_id=user.id, topic_id=body.topic_id, title=body.title, exam_date=body.exam_date,
        intensity=body.intensity, created_at=now,
    )
    db.add(exam)
    db.commit()
    log.info("exam created", extra={"user_id": user.id, "exam_id": exam.id, "topic_id": exam.topic_id})
    return exam_view(db, user.id, exam, today, now)


@router.patch("/{exam_id}", response_model=ExamOut)
def patch_exam(exam_id: str, body: ExamPatchIn, auth: CurrentAuth, db: DB):
    now = clock.now()
    user = gamification.lock_user(db, auth.user.id)
    today = clock.local_date(now, user.timezone)
    exam = _owned(db, exam_id, user.id)
    changes = body.model_dump(exclude_unset=True)
    if "exam_date" in changes:
        _check_date(changes["exam_date"], today)
        if _active_for_topic(db, user.id, exam.topic_id, today, exclude=exam.id):
            raise HTTPException(status.HTTP_409_CONFLICT, "Topik ini sudah punya ujian yang akan datang.")
    for field, value in changes.items():
        setattr(exam, field, value)
    db.commit()
    return exam_view(db, user.id, exam, today, now)


@router.delete("/{exam_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_exam(exam_id: str, auth: CurrentAuth, db: DB):
    db.delete(_owned(db, exam_id, auth.user.id))
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
