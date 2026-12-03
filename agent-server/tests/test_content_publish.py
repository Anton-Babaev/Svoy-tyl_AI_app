"""Тест публикации черновика контента на сайт (HTTP мокается)."""

from unittest.mock import MagicMock

from app.models import ContentDraft
from app.services import site_publish


def test_publish_event_draft(session, monkeypatch):
    draft = ContentDraft(
        content_type="event",
        title="Круглый стол",
        payload={
            "title": "Круглый стол",
            "description": "Описание",
            "start_date": "2026-12-10T10:00:00+03:00",
            "end_date": "2026-12-10T12:00:00+03:00",
            "location": "Москва",
        },
        status="pending_approval",
    )
    session.add(draft)
    session.commit()

    fake_resp = MagicMock()
    fake_resp.json.return_value = {"ok": True, "id": 5}
    fake_resp.raise_for_status = MagicMock()
    mock_client = MagicMock()
    mock_client.__enter__.return_value = mock_client
    mock_client.post.return_value = fake_resp
    monkeypatch.setattr("app.services.site_publish.httpx.Client", lambda **kw: mock_client)

    result = site_publish.publish_draft(session, draft)

    assert result["ok"] is True
    assert draft.status == "published"
    args, kwargs = mock_client.post.call_args
    assert args[0].endswith("/api/events/")
    assert kwargs["data"]["title"] == "Круглый стол"
    assert kwargs["headers"]["Authorization"] == "Bearer test-site-key"


def test_publish_team_member_draft(session, monkeypatch):
    draft = ContentDraft(
        content_type="team",
        title="Иванов Иван",
        payload={"full_name": "Иванов Иван", "position": "Председатель", "member_type": "employee"},
        status="pending_approval",
    )
    session.add(draft)
    session.commit()

    fake_resp = MagicMock()
    fake_resp.json.return_value = {"ok": True, "id": 7}
    fake_resp.raise_for_status = MagicMock()
    mock_client = MagicMock()
    mock_client.__enter__.return_value = mock_client
    mock_client.post.return_value = fake_resp
    monkeypatch.setattr("app.services.site_publish.httpx.Client", lambda **kw: mock_client)

    result = site_publish.publish_draft(session, draft)

    assert result["ok"] is True
    args, kwargs = mock_client.post.call_args
    assert args[0].endswith("/api/team/")
    assert kwargs["data"]["full_name"] == "Иванов Иван"


def test_approve_draft_error_is_generic(client, auth_headers, session, monkeypatch):
    """Детали ошибки публикации не утекают наружу (только generic-сообщение)."""
    draft = ContentDraft(
        content_type="measure",
        title="Мера",
        payload={"title": "Мера", "description": "x"},
        status="pending_approval",
    )
    session.add(draft)
    session.commit()

    def _boom(db, d):
        raise RuntimeError("secret-internal-detail")

    monkeypatch.setattr("app.services.site_publish.publish_draft", _boom)

    r = client.post(f"/content/{draft.id}/approve", headers=auth_headers)
    assert r.status_code == 502
    assert r.json()["detail"] == "Ошибка публикации на сайт"
