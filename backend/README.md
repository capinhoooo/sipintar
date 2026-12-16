# Si Pintar backend

FastAPI + MySQL 8 + Groq. Implements `../docs/API.md`.

## Setup

Requires Docker Desktop and Python 3.14.

1. Create `backend/.env` from the template below (it is gitignored). Generate `SECRET_KEY` with
   `python3 -c "import secrets; print(secrets.token_urlsafe(48))"`.
2. Start MySQL, install, migrate, run:

```bash
cd backend
docker compose up -d                     # MySQL 8.4 on 127.0.0.1:3306
python3.14 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/alembic upgrade head
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000
```

The debug app calls `http://localhost:8000`; run `adb reverse tcp:8000 tcp:8000` after connecting a phone or emulator. Check with `curl localhost:8000/health`.
API docs are at `/docs` when `APP_ENV` is not `production`.

The server starts without Groq or Gmail credentials. Chat and quiz then return 503, and `/auth/start` returns 503
unless `EMAIL_BACKEND=console` (development only: emails, including login codes, are written to the server log
instead of being sent).

### .env template

```
APP_ENV=development
LOG_LEVEL=INFO

MYSQL_ROOT_PASSWORD=change-me-root
MYSQL_DATABASE=sipintar
MYSQL_USER=sipintar
MYSQL_PASSWORD=change-me
MYSQL_PORT=3306
DATABASE_URL=mysql+pymysql://sipintar:change-me@127.0.0.1:3306/sipintar?charset=utf8mb4

SECRET_KEY=
PUBLIC_BASE_URL=http://localhost:8000
SESSION_TTL_DAYS=180

GROQ_API_KEY=
GROQ_CHAT_MODEL=openai/gpt-oss-120b
GROQ_QUIZ_MODEL=openai/gpt-oss-120b
GROQ_VISION_MODEL=qwen/qwen3.8-27b
GROQ_WHISPER_MODEL=whisper-large-v3-turbo
GROQ_AUDIO_TIMEOUT_SECONDS=180
AI_SOURCE_CHAR_BUDGET=14000

EMAIL_BACKEND=smtp
GMAIL_ADDRESS=
GMAIL_APP_PASSWORD=
EMAIL_FROM_NAME=Si Pintar

SCHEDULER_ENABLED=true
```

MySQL only reads the `MYSQL_*` passwords when the volume is first created. If you change them later, run
`docker compose down -v` (this deletes the database) and migrate again.

`GROQ_VISION_MODEL` is a Groq preview model (the only vision model listed on 2026-11-21); check
console.groq.com/docs/vision if photo extraction starts failing. `AI_SOURCE_CHAR_BUDGET` caps how much PDF or lecture
text goes into one Groq call, sized for the 8K tokens per minute limit of `openai/gpt-oss-120b` on the developer plan.
Raise it on a higher tier.

Uploaded photos, PDFs and audio are parsed in memory and never written to disk or the database. Extracted PDF text
is kept 24 hours and then purged by the scheduler.

`PUBLIC_BASE_URL` is used for unsubscribe links in emails, so it must be reachable from wherever the email is opened.

## Groq API key

1. Sign in at https://console.groq.com and open **API Keys** (https://console.groq.com/keys).
2. Create a key and put it in `GROQ_API_KEY`.

Chat and quiz both default to `openai/gpt-oss-120b`. Quizzes use strict `json_schema` structured output, and the
server still validates every question (4 distinct options, `answer_index` 0..3, exact count) and retries once.

## Gmail App Password

Emails go through `smtp.gmail.com:587` with STARTTLS.

1. Turn on 2-Step Verification for the Google account that will send mail.
2. Open https://myaccount.google.com/apppasswords, create an app password, and copy the 16-character code.
3. Set `GMAIL_ADDRESS` to that account and `GMAIL_APP_PASSWORD` to the code (spaces are ignored).

App passwords are not available for accounts that use only security keys for 2-Step Verification, for most work or
school accounts, or with Advanced Protection. Changing the Google password revokes them. Gmail allows roughly
2,000 messages a day through SMTP.

## Tests

```bash
.venv/bin/python -m pytest -q
```

Tests use in-memory SQLite with Groq and SMTP mocked. To run the same suite against MySQL, point
`TEST_DATABASE_URL` at a database whose name ends in `_test` (tables are dropped between tests):

```bash
docker exec sipintar-mysql mysql -uroot -p"$MYSQL_ROOT_PASSWORD" \
  -e "CREATE DATABASE IF NOT EXISTS sipintar_test; GRANT ALL ON sipintar_test.* TO 'sipintar'@'%';"
TEST_DATABASE_URL='mysql+pymysql://sipintar:change-me@127.0.0.1:3306/sipintar_test?charset=utf8mb4' .venv/bin/python -m pytest -q
```

## Notes

- Rate limits for AI endpoints and code verification are in-process. Run a single uvicorn worker, or move them to
  Redis before scaling out. OTP send limits are stored in MySQL.
- The reminder scheduler runs inside the API process every 15 minutes. `email_log` keeps sends idempotent, so
  multiple workers will not double-send.
- `/ready` checks the database. `/health` is a plain liveness check.
