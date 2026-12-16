import logging
from typing import Annotated

from fastapi import APIRouter, File, Form, HTTPException, UploadFile, status

from .. import ai
from ..deps import CurrentAuth
from ..ratelimit import enforce_ai_limit
from ..schemas import TopicId, VisionOut
from ..uploads import FORM_OVERHEAD, IMAGE_MAX, image_mime, read_upload

router = APIRouter(prefix="/vision", tags=["vision"])
log = logging.getLogger("sipintar.vision")


@router.post("/extract", response_model=VisionOut, max_body_size=IMAGE_MAX + FORM_OVERHEAD)
def extract(auth: CurrentAuth, image: Annotated[UploadFile, File()], topic_id: Annotated[TopicId, Form()]):
    enforce_ai_limit("vision", auth.user.id)
    data = read_upload(image, IMAGE_MAX, "Ukuran foto maksimal 4 MB.")
    mime = image_mime(data)
    if mime is None:
        raise HTTPException(status.HTTP_415_UNSUPPORTED_MEDIA_TYPE, "Foto harus berformat JPEG, PNG, atau WebP.")
    try:
        out = ai.extract_from_image(data, mime, topic_id)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Layanan AI sedang tidak tersedia. Coba lagi nanti.")
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, "Foto gagal dibaca. Coba lagi sebentar lagi.")
    finally:
        del data
    if not out["text"]:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Tidak ada teks soal yang terbaca. Coba foto ulang dengan cahaya cukup dan tulisan yang jelas.")
    log.info("photo extracted", extra={"user_id": auth.user.id, "topic_id": out["topic_id"], "chars": len(out["text"])})
    return out
