import logging
import uuid
from datetime import timedelta

from fastapi import APIRouter, BackgroundTasks, HTTPException, Request, Response, status
from sqlalchemy import func, select, update
from sqlalchemy.exc import IntegrityError

from .. import clock
from ..config import get_settings
from ..deps import DB, CurrentAuth
from ..models import AuthSession, OtpCode, User
from ..notifications import send_otp
from ..ratelimit import limiter
from ..schemas import AuthStartIn, AuthStartOut, AuthVerifyIn, AuthVerifyOut
from ..security import hash_otp, hash_token, new_otp, new_session_token, otp_matches
from ..vacation import user_view

router = APIRouter(prefix="/auth", tags=["auth"])
log = logging.getLogger("sipintar.auth")

OTP_TTL = timedelta(minutes=10)
OTP_MAX_ATTEMPTS = 5
EMAIL_LIMIT, EMAIL_WINDOW = 3, timedelta(minutes=10)
# With 4 digit codes this caps guesses at 50 per email per day (5 attempts x 10 codes).
EMAIL_DAILY_LIMIT, EMAIL_DAILY_WINDOW = 10, timedelta(hours=24)
IP_LIMIT, IP_WINDOW = 10, timedelta(hours=1)
TOO_MANY = "Terlalu banyak permintaan kode. Tunggu beberapa menit lalu coba lagi."
BAD_CODE = "Kode salah atau sudah kedaluwarsa."


def _client_ip(request: Request) -> str:
    return request.client.host if request.client else "unknown"


@router.post("/start", response_model=AuthStartOut)
def start(body: AuthStartIn, request: Request, db: DB, background: BackgroundTasks):
    if not get_settings().email_configured:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Layanan email sedang tidak tersedia. Coba lagi nanti.")
    now, ip = clock.now(), _client_ip(request)

    def recent(*cond) -> int:
        return db.scalar(select(func.count()).select_from(OtpCode).where(*cond))

    if recent(OtpCode.email == body.email, OtpCode.created_at >= now - EMAIL_WINDOW) >= EMAIL_LIMIT:
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, TOO_MANY)
    if recent(OtpCode.email == body.email, OtpCode.created_at >= now - EMAIL_DAILY_WINDOW) >= EMAIL_DAILY_LIMIT:
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Batas permintaan kode hari ini sudah tercapai. Coba lagi besok.")
    if recent(OtpCode.ip == ip, OtpCode.created_at >= now - IP_WINDOW) >= IP_LIMIT:
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, TOO_MANY)

    user = db.scalar(select(User).where(User.email == body.email))
    if user is None:
        user = User(name=body.name, email=body.email, timezone=body.timezone)
        db.add(user)
        try:
            db.flush()
        except IntegrityError:
            db.rollback()
            user = db.scalar(select(User).where(User.email == body.email))

    db.execute(update(OtpCode).where(OtpCode.user_id == user.id, OtpCode.used_at.is_(None)).values(used_at=now))
    code, code_id = new_otp(), str(uuid.uuid4())
    db.add(OtpCode(
        id=code_id, user_id=user.id, email=body.email, ip=ip, code_hash=hash_otp(code_id, code),
        pending_name=body.name, pending_timezone=body.timezone, expires_at=now + OTP_TTL, created_at=now,
    ))
    db.commit()

    # Greets with the stored name so an unverified caller cannot inject text into someone else's inbox.
    background.add_task(send_otp, user.id, user.email, user.name, code_id, code)
    log.info("otp issued", extra={"user_id": user.id})
    return AuthStartOut(expires_in=int(OTP_TTL.total_seconds()))


@router.post("/verify", response_model=AuthVerifyOut)
def verify(body: AuthVerifyIn, request: Request, db: DB):
    if not limiter.hit(f"verify:{_client_ip(request)}", 30, 600):
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Terlalu banyak percobaan. Tunggu beberapa menit lalu coba lagi.")
    now = clock.now()
    user = db.scalar(select(User).where(User.email == body.email))
    otp = None
    if user is not None:
        otp = db.scalar(
            select(OtpCode)
            .where(OtpCode.user_id == user.id, OtpCode.used_at.is_(None))
            .order_by(OtpCode.created_at.desc())
            .limit(1)
            .with_for_update()
        )
    if otp is None or otp.expires_at <= now or otp.attempts >= OTP_MAX_ATTEMPTS:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, BAD_CODE)

    if not otp_matches(otp.id, body.code, otp.code_hash):
        otp.attempts += 1
        if otp.attempts >= OTP_MAX_ATTEMPTS:
            otp.used_at = now
        db.commit()
        log.info("otp mismatch", extra={"user_id": user.id, "attempts": otp.attempts})
        if otp.used_at:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Kode salah terlalu banyak kali. Minta kode baru.")
        raise HTTPException(status.HTTP_400_BAD_REQUEST, BAD_CODE)

    otp.used_at = now
    user.name, user.timezone = otp.pending_name, otp.pending_timezone
    user.verified_at = user.verified_at or now
    token = new_session_token()
    db.add(AuthSession(
        user_id=user.id, token_hash=hash_token(token),
        expires_at=now + timedelta(days=get_settings().session_ttl_days), created_at=now, last_used_at=now,
    ))
    db.commit()
    log.info("login", extra={"user_id": user.id})
    return {"token": token, "user": user_view(db, user, now)}


@router.post("/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(auth: CurrentAuth, db: DB):
    db.delete(auth.session)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
