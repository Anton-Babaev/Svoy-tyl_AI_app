"""Общие утилиты для исходящих HTTP-запросов.

Ретраи с экспоненциальным backoff применяются ТОЛЬКО к идемпотентным вызовам
(LLM-генерация, чтение лент). Для НЕидемпотентных POST (публикация в соцсети/
на сайт) авторетраи опасны — повторная публикация управляется вручную через
POST /news/{id}/retry и статусы partial/failed.
"""

import logging
import time
from collections.abc import Callable

import httpx

log = logging.getLogger("app.http")

RETRYABLE_STATUS = {429, 500, 502, 503, 504}


def with_retry(
    fn: Callable[[], httpx.Response],
    *,
    max_attempts: int = 3,
    base_delay: float = 0.5,
) -> httpx.Response:
    """Повторяет идемпотентный запрос при сетевых ошибках и 429/5xx (backoff)."""
    last_exc: Exception | None = None
    for attempt in range(max_attempts):
        try:
            resp = fn()
        except httpx.TransportError as exc:  # сеть/таймаут/DNS
            last_exc = exc
            log.warning("http retryable error (attempt %s/%s): %s", attempt + 1, max_attempts, exc)
        else:
            if resp.status_code in RETRYABLE_STATUS and attempt < max_attempts - 1:
                log.warning(
                    "http %s (attempt %s/%s), retrying", resp.status_code, attempt + 1, max_attempts
                )
                time.sleep(base_delay * (2 ** attempt))
                continue
            return resp
        if attempt < max_attempts - 1:
            time.sleep(base_delay * (2 ** attempt))
    raise last_exc  # type: ignore[misc]
