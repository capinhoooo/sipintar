import logging
import time
import uuid
from contextlib import asynccontextmanager
from datetime import UTC, datetime, timedelta
from http import HTTPStatus

from apscheduler.schedulers.background import BackgroundScheduler
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.datastructures import Headers
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.formparsers import MultiPartParser

from .config import get_settings
from .db import init_engine
from .logging_setup import configure_logging
from .maintenance import purge_expired_sources
from .notifications import run_reminders
from .routers import auth, chats, exams, lectures, me, misc, quizzes, review, sources, vision
from .uploads import AUDIO_MAX, FORM_OVERHEAD, IMAGE_MAX, PDF_MAX

# Photos, PDFs and audio must never touch disk. Starlette spools parts over this size to a temp file,
# so raise it to the largest accepted upload; max_body_size bounds what can arrive at all.
MultiPartParser.spool_max_size = AUDIO_MAX + FORM_OVERHEAD
JSON_MAX_BODY = 1024 * 1024
UPLOAD_LIMITS = {
    "/vision/extract": (IMAGE_MAX + FORM_OVERHEAD, "Ukuran foto maksimal 4 MB."),
    "/sources/pdf": (PDF_MAX + FORM_OVERHEAD, "Ukuran PDF maksimal 10 MB."),
    "/lectures": (AUDIO_MAX + FORM_OVERHEAD, "Ukuran rekaman maksimal 25 MB."),
}

log = logging.getLogger("sipintar")

DEFAULT_DETAIL = {
    400: "Permintaan tidak valid.",
    401: "Sesi kamu sudah berakhir. Silakan masuk lagi.",
    403: "Akses ditolak.",
    404: "Data tidak ditemukan.",
    405: "Metode tidak didukung.",
    409: "Terjadi konflik data.",
    413: "Data yang dikirim terlalu besar.",
    429: "Terlalu banyak permintaan. Coba lagi sebentar lagi.",
}

FIELD_MESSAGES = {
    "name": "Nama wajib diisi, maksimal 60 karakter.",
    "email": "Format email tidak valid.",
    "timezone": "Zona waktu tidak dikenali.",
    "code": "Kode harus 4 digit angka.",
    "content": "Pesan wajib diisi, maksimal 2000 karakter.",
    "mode": "Mode tidak dikenali.",
    "intent": "Intent harus hint atau reveal.",
    "seed": "Pesan pembuka maksimal 2000 karakter.",
    "topic_id": "Topik tidak dikenali.",
    "difficulty": "Tingkat kesulitan harus easy, medium, atau hard.",
    "count": "Jumlah soal harus 5, 10, atau 15.",
    "focus": "Fokus materi maksimal 100 karakter.",
    "answers": "Jawaban harus berupa daftar angka -1 sampai 3, satu untuk tiap soal.",
    "daily_goal_xp": "Target harian harus 10, 20, 30, atau 50 XP.",
    "reminder_hour": "Jam pengingat harus antara 0 dan 23.",
    "limit": "Parameter limit tidak valid.",
    "offset": "Parameter offset tidak valid.",
    "token": "Token tidak valid.",
    "question_index": "Nomor soal tidak valid.",
    "chosen_index": "Pilihan jawaban harus angka 0 sampai 3.",
    "grade": "Penilaian harus again, hard, good, atau easy.",
    "source_ref": "Rekaman kuliah tidak dikenali.",
    "days": "Lama libur harus 3, 7, atau 14 hari.",
    "title": "Judul wajib diisi, maksimal 60 karakter.",
    "exam_date": "Tanggal ujian harus berformat YYYY-MM-DD.",
    "intensity": "Intensitas harus santai, normal, atau ngebut.",
    "text": "Teks materi wajib diisi, maksimal 4000 karakter.",
    "page_from": "Rentang halaman tidak valid.",
    "page_to": "Rentang halaman tidak valid.",
    "concepts": "Maksimal 8 konsep, masing-masing maksimal 60 karakter.",
    "source": "Sumber materi tidak valid.",
    "image": "Foto wajib dikirim (JPEG, PNG, atau WebP).",
    "file": "File PDF wajib dikirim.",
    "audio": "Rekaman wajib dikirim.",
    "duration_sec": "Durasi rekaman harus 1 sampai 5400 detik.",
    "marks": "Penanda harus berupa daftar detik (angka bulat), maksimal 100.",
}


def _validation_message(exc: RequestValidationError) -> str:
    for err in exc.errors():
        if err.get("type") == "json_invalid":
            return "Format JSON tidak valid."
        if err.get("type") == "extra_forbidden":
            return f"Kolom '{err['loc'][-1]}' tidak dikenali."
        for part in reversed(err.get("loc", ())):
            if isinstance(part, str) and part in FIELD_MESSAGES:
                return FIELD_MESSAGES[part]
    return "Data yang dikirim tidak valid."


class DeclaredSizeGuard:
    """Rejects a declared oversize body before it is read. Starlette's limiter would answer those in plain text,
    breaking the JSON error contract; route-level max_body_size still enforces bodies sent without Content-Length."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] == "http":
            limit, message = UPLOAD_LIMITS.get(scope["path"], (JSON_MAX_BODY, DEFAULT_DETAIL[413]))
            declared = Headers(scope=scope).get("content-length", "")
            if declared.isdigit() and int(declared) > limit:
                await JSONResponse({"detail": message}, status_code=413)(scope, receive, send)
                return
        await self.app(scope, receive, send)


def _start_scheduler() -> BackgroundScheduler:
    scheduler = BackgroundScheduler(timezone="UTC", job_defaults={"coalesce": True, "max_instances": 1})
    scheduler.add_job(
        run_reminders, "interval", minutes=15, id="reminders", misfire_grace_time=300,
        next_run_time=datetime.now(UTC) + timedelta(seconds=30),
    )
    scheduler.add_job(
        purge_expired_sources, "interval", minutes=30, id="purge_sources", misfire_grace_time=600,
        next_run_time=datetime.now(UTC) + timedelta(seconds=60),
    )
    scheduler.start()
    return scheduler


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    init_engine()
    scheduler = _start_scheduler() if settings.scheduler_enabled else None
    log.info("startup", extra={
        "env": settings.app_env, "ai_configured": settings.ai_configured,
        "email_configured": settings.email_configured, "email_backend": settings.email_backend,
        "scheduler": bool(scheduler),
    })
    yield
    if scheduler:
        scheduler.shutdown(wait=False)


def create_app(use_lifespan: bool = True) -> FastAPI:
    settings = get_settings()
    configure_logging(settings.log_level)
    is_prod = settings.app_env == "production"
    app = FastAPI(
        title="Si Pintar API",
        lifespan=lifespan if use_lifespan else None,
        docs_url=None if is_prod else "/docs",
        redoc_url=None,
        openapi_url=None if is_prod else "/openapi.json",
    )

    # Added before request_log so rejected uploads are still logged.
    app.add_middleware(DeclaredSizeGuard)

    @app.middleware("http")
    async def request_log(request: Request, call_next):
        request_id = uuid.uuid4().hex[:12]
        start = time.perf_counter()
        try:
            response = await call_next(request)
        except Exception:
            log.exception("unhandled error", extra={"request_id": request_id, "path": request.url.path})
            response = JSONResponse({"detail": "Terjadi kesalahan di server. Coba lagi nanti."}, status_code=500)
        response.headers["X-Request-ID"] = request_id
        log.info("request", extra={
            "request_id": request_id, "method": request.method, "path": request.url.path,
            "status": response.status_code, "duration_ms": round((time.perf_counter() - start) * 1000, 1),
            "user_id": getattr(request.state, "user_id", None),
        })
        return response

    @app.exception_handler(StarletteHTTPException)
    async def http_error(request: Request, exc: StarletteHTTPException):
        detail = exc.detail
        if not isinstance(detail, str) or detail == HTTPStatus(exc.status_code).phrase:
            detail = DEFAULT_DETAIL.get(exc.status_code, "Terjadi kesalahan.")
        return JSONResponse({"detail": detail}, status_code=exc.status_code, headers=getattr(exc, "headers", None))

    @app.exception_handler(RequestValidationError)
    async def validation_error(request: Request, exc: RequestValidationError):
        return JSONResponse({"detail": _validation_message(exc)}, status_code=422)

    for r in (
        misc.router, auth.router, me.router, chats.router, quizzes.router, review.router, vision.router, sources.router,
        lectures.router, exams.router,
    ):
        # Route-level limits; upload routes declare larger ones.
        app.include_router(r, max_body_size=JSON_MAX_BODY)
    return app


app = create_app()
