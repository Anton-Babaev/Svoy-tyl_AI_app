"""Тесты учётных записей соцсетей: создание (шифрование), список, удаление."""

import json

from app.models import SocialAccount
from app.security import decrypt_text


def test_create_account_encrypts_credential(client, auth_headers, session):
    credential = {"access_token": "super-secret-token", "owner_id": -12345}
    r = client.post(
        "/social/accounts",
        json={"platform": "vk", "name": "Моя группа", "credential": credential},
        headers=auth_headers,
    )
    assert r.status_code == 201, r.text
    account_id = r.json()["id"]

    stored = session.query(SocialAccount).filter_by(id=account_id).first()
    assert stored is not None
    # plaintext-токен не должен храниться в БД
    assert "super-secret-token" not in stored.credential_enc
    assert stored.credential_enc != json.dumps(credential, ensure_ascii=False)
    # но должен корректно расшифровываться обратно
    assert json.loads(decrypt_text(stored.credential_enc)) == credential


def test_list_accounts(client, auth_headers):
    client.post(
        "/social/accounts",
        json={"platform": "vk", "name": "ВК", "credential": {"access_token": "a"}},
        headers=auth_headers,
    )
    client.post(
        "/social/accounts",
        json={"platform": "telegram", "name": "ТГ", "credential": {"bot_token": "b"}},
        headers=auth_headers,
    )
    r = client.get("/social/accounts", headers=auth_headers)
    assert r.status_code == 200
    data = r.json()
    assert len(data) == 2
    # сортировка по платформе: telegram < vk
    assert [a["platform"] for a in data] == ["telegram", "vk"]
    # credential не отдаётся наружу
    assert all("credential" not in a for a in data)


def test_delete_account(client, auth_headers):
    created = client.post(
        "/social/accounts",
        json={"platform": "ok", "name": "ОК", "credential": {"token": "x"}},
        headers=auth_headers,
    ).json()

    r = client.delete(f"/social/accounts/{created['id']}", headers=auth_headers)
    assert r.status_code == 204

    lst = client.get("/social/accounts", headers=auth_headers)
    assert lst.json() == []
