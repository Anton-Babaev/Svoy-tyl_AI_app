"""Тесты регистрации устройства и авторизации."""

from tests.conftest import REGISTRATION_CODE


def test_register_success(client):
    r = client.post(
        "/auth/register",
        json={"name": "pixel-7", "registration_code": REGISTRATION_CODE},
    )
    assert r.status_code == 201, r.text
    data = r.json()
    assert data["token"]
    assert data["device"]["name"] == "pixel-7"
    assert data["device"]["enabled"] is True


def test_register_wrong_code(client):
    r = client.post(
        "/auth/register",
        json={"name": "pixel-7", "registration_code": "wrong-code"},
    )
    assert r.status_code == 403, r.text


def test_me_with_token(client):
    r = client.post(
        "/auth/register",
        json={"name": "pixel-7", "registration_code": REGISTRATION_CODE},
    )
    token = r.json()["token"]

    me = client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert me.status_code == 200, me.text
    assert me.json()["name"] == "pixel-7"


def test_me_without_token_401(client):
    r = client.get("/auth/me")
    assert r.status_code == 401


def test_me_with_invalid_token_401(client):
    r = client.get("/auth/me", headers={"Authorization": "Bearer bogus-token"})
    assert r.status_code == 401
