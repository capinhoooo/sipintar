import logging
from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, status
from fastapi.responses import HTMLResponse
from sqlalchemy import text

from ..catalog import TOPICS
from ..deps import DB
from ..email_templates import unsubscribe_page
from ..models import User
from ..schemas import TopicOut
from ..security import UNSUBSCRIBE_CATEGORIES, read_unsubscribe_token

router = APIRouter()
log = logging.getLogger("sipintar.misc")


@router.get("/health")
def health():
    return {"status": "ok"}


@router.get("/ready")
def ready(db: DB):
    try:
        db.execute(text("SELECT 1"))
    except Exception:
        log.exception("readiness check failed")
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Database tidak tersedia.")
    return {"status": "ok"}


@router.get("/topics", response_model=list[TopicOut])
def topics():
    return TOPICS


def _unsubscribe(token: str, db) -> HTMLResponse:
    parsed = read_unsubscribe_token(token)
    user = db.get(User, parsed[0]) if parsed else None
    if user is None:
        return HTMLResponse(unsubscribe_page(False), status_code=status.HTTP_400_BAD_REQUEST)
    category = parsed[1]
    setattr(user, UNSUBSCRIBE_CATEGORIES[category], False)
    db.commit()
    log.info("unsubscribed", extra={"user_id": user.id, "category": category})
    return HTMLResponse(unsubscribe_page(True, category))


Token = Annotated[str, Query(max_length=512)]


@router.get("/email/unsubscribe", response_class=HTMLResponse)
def unsubscribe(token: Token, db: DB):
    return _unsubscribe(token, db)


# RFC 8058 one-click unsubscribe: mail providers POST to the List-Unsubscribe URL.
@router.post("/email/unsubscribe", response_class=HTMLResponse)
def unsubscribe_one_click(token: Token, db: DB):
    return _unsubscribe(token, db)
