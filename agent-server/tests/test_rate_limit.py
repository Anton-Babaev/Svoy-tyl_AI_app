"""Тесты rate-limiting (регистрация и команды агента)."""

from app.rate_limit import RateLimiter


def test_register_rate_limited(client, monkeypatch):
    from app.routers import auth as auth_router

    monkeypatch.setattr(
        auth_router, "register_limiter", RateLimiter(max_requests=2, window_seconds=60)
    )
    payload = {"name": "x", "registration_code": "wrong-code"}
    r1 = client.post("/auth/register", json=payload)
    r2 = client.post("/auth/register", json=payload)
    r3 = client.post("/auth/register", json=payload)
    assert r1.status_code == 403
    assert r2.status_code == 403
    assert r3.status_code == 429


def test_command_rate_limited(client, auth_headers, monkeypatch):
    from app.routers import agent as agent_router

    monkeypatch.setattr(
        agent_router, "command_limiter", RateLimiter(max_requests=1, window_seconds=60)
    )
    monkeypatch.setattr(
        agent_router.agent_service,
        "run_agent",
        lambda db, t: {"reply": "ok", "status": "executed", "actions": []},
    )
    r1 = client.post("/agent/command", json={"transcript": "привет"}, headers=auth_headers)
    r2 = client.post("/agent/command", json={"transcript": "привет"}, headers=auth_headers)
    assert r1.status_code == 200
    assert r2.status_code == 429
