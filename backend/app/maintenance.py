import logging
from datetime import datetime

from sqlalchemy import delete

from . import clock
from .db import SessionLocal
from .models import StudySource

log = logging.getLogger("sipintar.maintenance")


def purge_expired_sources(now: datetime | None = None) -> int:
    """Scheduler job. Deletes extracted PDF text past its 24 hour lifetime."""
    now = now or clock.now()
    with SessionLocal() as db:
        deleted = db.execute(delete(StudySource).where(StudySource.expires_at <= now)).rowcount
        db.commit()
    if deleted:
        log.info("expired sources purged", extra={"count": deleted})
    return deleted
