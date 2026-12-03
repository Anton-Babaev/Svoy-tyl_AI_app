"""Тесты учётных записей соцсетей: создание (шифрование), список, удаление."""

import json
from unittest.mock import MagicMock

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


def test_telegram_escapes_html(monkeypatch):
    """Telegram-публикация (parse_mode=HTML) экранирует заголовок/текст."""
    from app.services.social.telegram import TelegramPublisher

    fake_resp = MagicMock()
    fake_resp.json.return_value = {"ok": True, "result": {"message_id": 1}}
    fake_resp.raise_for_status = MagicMock()
    mock_client = MagicMock()
    mock_client.__enter__.return_value = mock_client
    mock_client.post.return_value = fake_resp
    monkeypatch.setattr("app.services.social.telegram.httpx.Client", lambda **kw: mock_client)

    pub = TelegramPublisher(bot_token="tok", chat_id="123")
    pub.publish("Заголовок <script>", "Текст & <b>жирный</b>")

    sent = mock_client.post.call_args.kwargs["json"]["text"]
    assert "<script>" not in sent
    assert "&lt;script&gt;" in sent
    assert "<b>жирный</b>" not in sent
