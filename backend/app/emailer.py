import logging
import re
import smtplib
import ssl
from collections.abc import Callable
from functools import cache
from email.message import EmailMessage
from email.utils import formataddr, make_msgid
from pathlib import Path

from sqlalchemy import update
from sqlalchemy.exc import IntegrityError

from . import clock
from .config import get_settings
from .db import SessionLocal
from .email_templates import Email
from .models import EmailLog

log = logging.getLogger("sipintar.email")

SMTP_HOST, SMTP_PORT = "smtp.gmail.com", 587
MAX_ATTEMPTS = 3
ASSET_DIR = Path(__file__).parent / "static" / "email"
# Escaped user content can never contain a literal quote, so only template markup matches.
CID_SRC = re.compile(r'src="cid:([a-z0-9-]+)"')


class EmailUnavailable(Exception):
    pass


@cache
def _image(name: str) -> bytes:
    return (ASSET_DIR / f"{name}.png").read_bytes()


def _build(to: str, email: Email, unsubscribe_url: str | None) -> EmailMessage:
    s = get_settings()
    msg = EmailMessage()
    msg["Subject"] = email.subject
    msg["From"] = formataddr((s.email_from_name, s.gmail_address or "noreply@localhost"))
    msg["To"] = to
    msg["Message-ID"] = make_msgid(domain="sipintar.local")
    if unsubscribe_url:
        msg["List-Unsubscribe"] = f"<{unsubscribe_url}>"
        msg["List-Unsubscribe-Post"] = "List-Unsubscribe=One-Click"
    cids = {name: make_msgid(domain="sipintar.local") for name in dict.fromkeys(CID_SRC.findall(email.html))}
    html = CID_SRC.sub(lambda m: f'src="cid:{cids[m.group(1)][1:-1]}"', email.html)
    msg.set_content(email.text)
    msg.add_alternative(html, subtype="html")
    # Gmail strips data: URIs and blocks remote images, so images ride along as multipart/related parts.
    html_part = msg.get_payload()[1]
    for name, cid in cids.items():
        html_part.add_related(_image(name), "image", "png", cid=cid, disposition="inline", filename=f"{name}.png")
    return msg


def transport_send(to: str, email: Email, unsubscribe_url: str | None = None) -> None:
    s = get_settings()
    if not s.email_configured:
        raise EmailUnavailable
    msg = _build(to, email, unsubscribe_url)
    if s.email_backend == "console":
        # Development only (blocked in production by Settings.email_configured).
        log.warning("console email backend", extra={"to": to, "subject": email.subject, "text": email.text})
        return
    with smtplib.SMTP(SMTP_HOST, SMTP_PORT, timeout=20) as smtp:
        smtp.starttls(context=ssl.create_default_context())
        smtp.login(s.gmail_address, s.gmail_app_password)
        smtp.send_message(msg)


def _claim(user_id: str, category: str, key: str) -> bool:
    """Reserves a dedupe key. Returns False if already sent or in flight; reclaims failed rows up to MAX_ATTEMPTS."""
    with SessionLocal() as db:
        db.add(EmailLog(user_id=user_id, category=category, dedupe_key=key, status="sending"))
        try:
            db.commit()
            return True
        except IntegrityError:
            db.rollback()
        res = db.execute(
            update(EmailLog)
            .where(EmailLog.dedupe_key == key, EmailLog.status == "failed", EmailLog.attempts < MAX_ATTEMPTS)
            .values(status="sending", attempts=EmailLog.attempts + 1)
        )
        db.commit()
        return res.rowcount == 1


def _finish(key: str, error: str | None) -> None:
    with SessionLocal() as db:
        values = {"status": "failed", "error": error[:500]} if error else {"status": "sent", "sent_at": clock.now(), "error": None}
        db.execute(update(EmailLog).where(EmailLog.dedupe_key == key).values(**values))
        db.commit()


def deliver(
    user_id: str, to: str, category: str, key: str, build: Callable[[], Email], unsubscribe_url: str | None = None
) -> bool:
    """Idempotent send logged in email_log. Never raises: runs in background tasks and the scheduler."""
    try:
        if not _claim(user_id, category, key):
            return False
        email = build()
        transport_send(to, email, unsubscribe_url)
    except Exception as e:
        log.error("email send failed", extra={"user_id": user_id, "category": category, "error_type": type(e).__name__})
        try:
            _finish(key, type(e).__name__)
        except Exception:
            log.exception("email_log update failed")
        return False
    _finish(key, None)
    log.info("email sent", extra={"user_id": user_id, "category": category})
    return True
