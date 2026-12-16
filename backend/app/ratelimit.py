import threading
import time
from collections import defaultdict, deque

from fastapi import HTTPException, status


class SlidingWindowLimiter:
    """In-process limiter. Good enough for a single uvicorn process; use Redis if scaled out."""

    def __init__(self) -> None:
        self._hits: dict[str, deque[float]] = defaultdict(deque)
        self._lock = threading.Lock()

    def hit(self, key: str, limit: int, window_seconds: int) -> bool:
        now = time.monotonic()
        with self._lock:
            q = self._hits[key]
            while q and q[0] <= now - window_seconds:
                q.popleft()
            if len(q) >= limit:
                return False
            q.append(now)
            return True

    def reset(self) -> None:
        with self._lock:
            self._hits.clear()


limiter = SlidingWindowLimiter()

AI_LIMITS = {
    "chat": [(10, 60), (200, 86400)],
    "quiz": [(4, 60), (40, 86400)],
    "explain": [(10, 60), (100, 86400)],
    "vision": [(5, 60), (40, 86400)],
    "pdf": [(3, 60), (20, 86400)],
    # Whisper is limited to 7200 audio seconds per hour for the whole org.
    "lecture": [(2, 600), (6, 86400)],
}


def enforce_ai_limit(kind: str, user_id: str) -> None:
    for limit, window in AI_LIMITS[kind]:
        if not limiter.hit(f"{kind}:{user_id}:{window}", limit, window):
            raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Terlalu banyak permintaan. Coba lagi sebentar lagi.")
