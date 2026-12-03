"""Тесты поиска по задачам/новостям/контенту."""

from datetime import datetime

from app.models import CalendarEvent


def test_search_finds_task_and_news(client, auth_headers, session):
    from app.services.news import create_news_post

    session.add(CalendarEvent(kind="task", title="Позвонить Иванову", start_at=datetime(2026, 12, 10, 10, 0)))
    create_news_post(session, title="Встреча с Ивановым", body="обсудить проект")
    r = client.get("/search", params={"q": "Иванов"}, headers=auth_headers)
    assert r.status_code == 200
    titles = {x["title"] for x in r.json()}
    assert "Позвонить Иванову" in titles
    assert "Встреча с Ивановым" in titles


def test_search_requires_min_length(client, auth_headers):
    r = client.get("/search", params={"q": "а"}, headers=auth_headers)
    assert r.status_code == 200
    assert r.json() == []
