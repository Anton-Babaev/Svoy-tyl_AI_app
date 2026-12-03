"""Тест публикации новости через коннектор «site» (HTTP мокается)."""

from unittest.mock import MagicMock

from app.models import NewsPost
from app.services import news as news_service


def _make_post(session, targets):
    post = NewsPost(
        source_kind="user",
        title="Заголовок",
        body="Текст новости",
        status="approved",
        targets=targets,
    )
    session.add(post)
    session.commit()
    return post


def test_publish_news_to_site(session, monkeypatch):
    post = _make_post(session, ["site"])

    fake_resp = MagicMock()
    fake_resp.json.return_value = {"ok": True, "id": 7}
    fake_resp.raise_for_status = MagicMock()

    mock_client = MagicMock()
    mock_client.__enter__.return_value = mock_client
    mock_client.post.return_value = fake_resp
    monkeypatch.setattr("app.services.social.site.httpx.Client", lambda **kw: mock_client)

    result = news_service.publish_news(session, post)

    assert result.status == "published"
    assert result.published_targets["site"]["ok"] is True
    assert result.published_targets["site"]["news_id"] == 7

    # Проверяем, что запрос ушёл на сайт с правильным телом и заголовком
    args, kwargs = mock_client.post.call_args
    assert args[0] == "https://site.example/api/news/publish/"
    assert kwargs["data"] == {"title": "Заголовок", "content": "Текст новости"}
    assert kwargs["headers"]["Authorization"] == "Bearer test-site-key"


def test_publish_to_site_error(session, monkeypatch):
    post = _make_post(session, ["site"])

    fake_resp = MagicMock()
    fake_resp.json.return_value = {"ok": False, "error": "boom"}
    fake_resp.raise_for_status = MagicMock()

    mock_client = MagicMock()
    mock_client.__enter__.return_value = mock_client
    mock_client.post.return_value = fake_resp
    monkeypatch.setattr("app.services.social.site.httpx.Client", lambda **kw: mock_client)

    result = news_service.publish_news(session, post)

    # Публикация помечена, но цель «site» отработала с ошибкой
    assert result.status == "published"
    assert result.published_targets["site"]["ok"] is False
    assert "boom" in result.published_targets["site"]["error"]
