import json
import logging
import uuid
from typing import Annotated

from fastapi import APIRouter, File, Form, HTTPException, Query, Response, UploadFile, status
from sqlalchemy import select

from .. import ai, clock
from ..config import get_settings
from ..deps import DB, CurrentAuth
from ..models import Lecture, ReviewCard
from ..ratelimit import enforce_ai_limit
from ..schemas import LectureDetailOut, LectureOut, TopicId
from ..uploads import AUDIO_MAX, FORM_OVERHEAD, is_mp4_audio, read_upload

router = APIRouter(prefix="/lectures", tags=["lectures"])
log = logging.getLogger("sipintar.lectures")

MAX_DURATION_SEC = 90 * 60
MAX_MARKS = 100
# Transcript window around a bookmark: a tap usually comes right after the important sentence.
MARK_BEFORE, MARK_AFTER = 45, 10
NOT_FOUND = "Rekaman kuliah tidak ditemukan."
BAD_MARKS = "Penanda harus berupa daftar detik (angka bulat), maksimal 100."


def _parse_marks(raw: str, duration: int) -> list[int]:
    try:
        marks = json.loads(raw)
    except json.JSONDecodeError:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, BAD_MARKS)
    if not isinstance(marks, list) or len(marks) > MAX_MARKS or any(type(m) is not int or m < 0 for m in marks):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, BAD_MARKS)
    return sorted({m for m in marks if m <= duration})


def _moment(segments: list[dict], at: int) -> str:
    near = [s["text"] for s in segments if s["end"] >= at - MARK_BEFORE and s["start"] <= at + MARK_AFTER]
    if not near and segments:
        near = [min(segments, key=lambda s: abs(s["start"] - at))["text"]]
    return " ".join(near)[-600:]


def _saved(db, user_id: str, lecture_ids: list[str]) -> set[str]:
    if not lecture_ids:
        return set()
    return set(db.scalars(
        select(ReviewCard.source_ref).where(
            ReviewCard.user_id == user_id, ReviewCard.source == "lecture", ReviewCard.source_ref.in_(lecture_ids)
        ).distinct()
    ))


def _view(lec: Lecture, saved: bool, detail: bool = False) -> dict:
    out = {
        "id": lec.id, "topic_id": lec.topic_id, "title": lec.title, "duration_sec": lec.duration_sec,
        "summary": lec.summary, "key_terms": lec.key_terms, "marked": lec.marked, "flashcards": len(lec.flashcards),
        "saved_to_review": saved, "created_at": lec.created_at,
    }
    if detail:
        out |= {"transcript": lec.transcript, "flashcard_items": lec.flashcards}
    return out


def _owned(db, lecture_id: str, user_id: str) -> Lecture:
    lec = db.scalar(select(Lecture).where(Lecture.id == lecture_id, Lecture.user_id == user_id))
    if lec is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, NOT_FOUND)
    return lec


@router.post("", response_model=LectureOut, max_body_size=AUDIO_MAX + FORM_OVERHEAD)
def create_lecture(
    auth: CurrentAuth, db: DB,
    audio: Annotated[UploadFile, File()],
    topic_id: Annotated[TopicId, Form()],
    duration_sec: Annotated[int, Form(ge=1, le=MAX_DURATION_SEC)],
    marks: Annotated[str, Form(max_length=2000)] = "[]",
):
    user = auth.user
    marks_sec = _parse_marks(marks, duration_sec)
    enforce_ai_limit("lecture", user.id)
    data = read_upload(audio, AUDIO_MAX, "Ukuran rekaman maksimal 25 MB.")
    if not is_mp4_audio(data):
        raise HTTPException(status.HTTP_415_UNSUPPORTED_MEDIA_TYPE, "Rekaman harus berformat M4A (AAC).")

    # Release the pooled connection while waiting on Groq.
    db.commit()
    try:
        heard = ai.transcribe(data, "kuliah.m4a")
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Layanan AI sedang tidak tersedia. Coba lagi nanti.")
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Rekaman gagal diubah jadi teks. Coba lagi sebentar lagi.")
    finally:
        # The audio only ever lived in memory; drop it before the slow summary call.
        del data
    if not heard["text"]:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Tidak ada suara yang bisa dikenali di rekaman ini.")

    segments = heard["segments"] or [{"start": 0.0, "end": float(duration_sec), "text": heard["text"]}]
    moments = [(m, _moment(segments, m)) for m in marks_sec]
    budget = get_settings().ai_source_char_budget - sum(len(c) for _, c in moments)
    excerpt = ai.condense([s["text"] for s in segments], max(2000, budget))
    try:
        out = ai.summarize_lecture(topic_id, excerpt, moments)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Layanan AI sedang tidak tersedia. Coba lagi nanti.")
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Rangkuman kuliah gagal dibuat. Coba lagi sebentar lagi.")

    duration = round(heard["duration"]) if heard["duration"] else duration_sec
    lec = Lecture(
        id=str(uuid.uuid4()), user_id=user.id, topic_id=topic_id, title=out["title"],
        duration_sec=max(1, min(duration, MAX_DURATION_SEC)), transcript=heard["text"], summary=out["summary"],
        key_terms=out["key_terms"], marked=out["marked"], flashcards=out["flashcards"], created_at=clock.now(),
    )
    db.add(lec)
    db.commit()
    log.info("lecture created", extra={"user_id": user.id, "lecture_id": lec.id, "duration_sec": lec.duration_sec, "marks": len(moments)})
    return _view(lec, False)


@router.get("", response_model=list[LectureOut])
def list_lectures(
    auth: CurrentAuth, db: DB,
    topic_id: TopicId | None = None,
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
    offset: Annotated[int, Query(ge=0)] = 0,
):
    stmt = select(Lecture).where(Lecture.user_id == auth.user.id)
    if topic_id:
        stmt = stmt.where(Lecture.topic_id == topic_id)
    rows = db.scalars(stmt.order_by(Lecture.created_at.desc(), Lecture.id).limit(limit).offset(offset)).all()
    saved = _saved(db, auth.user.id, [r.id for r in rows])
    return [_view(r, r.id in saved) for r in rows]


@router.get("/{lecture_id}", response_model=LectureDetailOut)
def get_lecture(lecture_id: str, auth: CurrentAuth, db: DB):
    lec = _owned(db, lecture_id, auth.user.id)
    return _view(lec, lec.id in _saved(db, auth.user.id, [lec.id]), detail=True)


@router.delete("/{lecture_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_lecture(lecture_id: str, auth: CurrentAuth, db: DB):
    db.delete(_owned(db, lecture_id, auth.user.id))
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
