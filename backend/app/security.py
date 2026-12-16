import base64
import hashlib
import hmac
import secrets

from .config import get_settings

UNSUBSCRIBE_CATEGORIES = {"streak": "notify_streak", "quiz_result": "notify_quiz_result", "weekly": "notify_weekly"}


def _key(purpose: str) -> bytes:
    # Domain-separated subkeys so one HMAC can never be replayed as another.
    return hmac.new(get_settings().secret_key.encode(), purpose.encode(), hashlib.sha256).digest()


def new_otp() -> str:
    return f"{secrets.randbelow(10_000):04d}"


def hash_otp(code_id: str, code: str) -> str:
    # Keyed hash: a 4 digit space is trivially brute-forced if stored as plain SHA-256.
    return hmac.new(_key("otp"), f"{code_id}:{code}".encode(), hashlib.sha256).hexdigest()


def otp_matches(code_id: str, code: str, stored_hash: str) -> bool:
    return hmac.compare_digest(hash_otp(code_id, code), stored_hash)


def new_session_token() -> str:
    return secrets.token_urlsafe(32)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def _b64(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def _unb64(data: str) -> bytes:
    return base64.urlsafe_b64decode(data + "=" * (-len(data) % 4))


def make_unsubscribe_token(user_id: str, category: str) -> str:
    payload = f"{user_id}:{category}".encode()
    sig = hmac.new(_key("unsubscribe"), payload, hashlib.sha256).digest()
    return f"{_b64(payload)}.{_b64(sig)}"


def read_unsubscribe_token(token: str) -> tuple[str, str] | None:
    try:
        payload_b64, sig_b64 = token.split(".", 1)
        payload, sig = _unb64(payload_b64), _unb64(sig_b64)
    except (ValueError, TypeError):
        return None
    expected = hmac.new(_key("unsubscribe"), payload, hashlib.sha256).digest()
    if not hmac.compare_digest(sig, expected):
        return None
    user_id, _, category = payload.decode(errors="replace").partition(":")
    if category not in UNSUBSCRIBE_CATEGORIES:
        return None
    return user_id, category
