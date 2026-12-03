"""Тесты retry-хелпера для идемпотентных HTTP-вызовов."""

from unittest.mock import MagicMock

from app.services.http import with_retry


def test_with_retry_success_first_try():
    resp = MagicMock()
    resp.status_code = 200
    fn = MagicMock(return_value=resp)
    assert with_retry(fn, max_attempts=3, base_delay=0) is resp
    assert fn.call_count == 1


def test_with_retry_retries_transient_then_succeeds():
    ok = MagicMock()
    ok.status_code = 200
    busy = MagicMock()
    busy.status_code = 502
    fn = MagicMock(side_effect=[busy, busy, ok])
    assert with_retry(fn, max_attempts=3, base_delay=0) is ok
    assert fn.call_count == 3


def test_with_retry_returns_last_response_after_attempts():
    busy = MagicMock()
    busy.status_code = 503
    fn = MagicMock(return_value=busy)
    resp = with_retry(fn, max_attempts=2, base_delay=0)
    assert resp is busy  # не бросает, возвращает последний ответ (дальше raise_for_status)
    assert fn.call_count == 2
