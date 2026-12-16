import logging
import re
import uuid
from datetime import timedelta
from typing import Annotated

from fastapi import APIRouter, File, Form, HTTPException, UploadFile, status

from .. import ai, clock
from ..config import get_settings
from ..deps import DB, CurrentAuth
from ..models import StudySource
from ..ratelimit import enforce_ai_limit
from ..schemas import SourceOut, TopicId
from ..uploads import FORM_OVERHEAD, PDF_MAX, PdfRejected, is_pdf, pdf_pages, read_upload

router = APIRouter(prefix="/sources", tags=["sources"])
log = logging.getLogger("sipintar.sources")

SOURCE_TTL = timedelta(hours=24)


def _filename(raw: str | None) -> str:
    name = re.split(r"[\\/]", raw or "")[-1]
    name = "".join(c for c in name if c.isprintable()).strip()
    return name[:120] or "catatan.pdf"


@router.post("/pdf", response_model=SourceOut, max_body_size=PDF_MAX + FORM_OVERHEAD)
def upload_pdf(auth: CurrentAuth, db: DB, file: Annotated[UploadFile, File()], topic_id: Annotated[TopicId, Form()]):
    user = auth.user
    enforce_ai_limit("pdf", user.id)
    data = read_upload(file, PDF_MAX, "Ukuran PDF maksimal 10 MB.")
    if not is_pdf(data):
        raise HTTPException(status.HTTP_415_UNSUPPORTED_MEDIA_TYPE, "File harus berupa PDF.")
    try:
        pages = pdf_pages(data)
    except PdfRejected as e:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, e.message)
    finally:
        del data
    if not any(p.strip() for p in pages):
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_CONTENT,
            "PDF ini tidak berisi teks yang bisa dibaca, mungkin hasil scan. Coba fitur Foto Soal untuk halaman tertentu.",
        )

    # Release the pooled connection while waiting on Groq.
    db.commit()
    material = ai.condense([f"[Halaman {i}]\n{p}" for i, p in enumerate(pages, start=1) if p.strip()], get_settings().ai_source_char_budget)
    try:
        concepts = ai.extract_concepts(topic_id, material)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Layanan AI sedang tidak tersedia. Coba lagi nanti.")
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Catatan gagal diproses. Coba lagi sebentar lagi.")

    now = clock.now()
    src = StudySource(
        id=str(uuid.uuid4()), user_id=user.id, topic_id=topic_id, filename=_filename(file.filename),
        page_texts=pages, concepts=concepts, expires_at=now + SOURCE_TTL, created_at=now,
    )
    db.add(src)
    db.commit()
    log.info("pdf source created", extra={"user_id": user.id, "source_id": src.id, "pages": len(pages)})
    return {"id": src.id, "filename": src.filename, "pages": len(pages), "concepts": concepts, "expires_at": src.expires_at}
