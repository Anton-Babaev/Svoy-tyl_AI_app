"""Простой in-memory rate limiter (скользящее окно).

Для однопользовательского приложения с одним процессом этого достаточно:
счётчики живут в памяти процесса и сбрасываются при рестарте. При переходе
на несколько воркеров/процессов нужен общий бэкенд (Redis и т.п.).
"""

import time
from collections import defaultdict, deque
from threading import Lock


class RateLimiter:
    """Скользящее окно: не более max_requests запросов за window_seconds."""

    def __init__(self, max_requests: int, window_seconds: float):
        self.max_requests = max_requests
        self.window = window_seconds
        self._hits: dict[str, deque] = defaultdict(deque)
        self._lock = Lock()

    def allow(self, key: str) -> bool:
        now = time.monotonic()
        with self._lock:
            dq = self._hits[key]
            while dq and now - dq[0] >= self.window:
                dq.popleft()
            if len(dq) >= self.max_requests:
                return False
            dq.append(now)
            return True


def client_ip(request) -> str:
    """Реальный IP клиента: за nginx берём первый адрес из X-Forwarded-For."""
    xff = request.headers.get("x-forwarded-for")
    if xff:
        return xff.split(",")[0].strip()
    return request.client.host if request.client else "unknown"
