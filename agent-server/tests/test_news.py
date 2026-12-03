"""Тесты новостей: создание, pending, approve, reject, правка."""

from app.services.news import create_news_post


def _seed_pending(session, title="Черновик", body="Текст", targets=None):
    """Создаёт новость со статусом pending_approval напрямую через сервис."""
    return create_news_post(
        session,
        title=title,
        body=body,
        targets=targets or ["site"],
        status="pending_approval",
    )


def test_create_news(client, auth_headers):
    r = client.post(
        "/news",
        json={"title": "Новость", "body": "Текст новости", "targets": ["site"]},
        headers=auth_headers,
    )
    assert r.status_code == 201, r.text
    data = r.json()
    assert data["title"] == "Новость"
    assert data["status"] == "pending_approval"


def test_pending_news(client, auth_headers, session):
    _seed_pending(session, title="Ждёт подтверждения")

    r = client.get("/news/pending", headers=auth_headers)
    assert r.status_code == 200
    data = r.json()
    assert [p["title"] for p in data] == ["Ждёт подтверждения"]
    assert all(p["status"] == "pending_approval" for p in data)


def test_approve_news_transitions_status(client, auth_headers, session):
    post = _seed_pending(session, title="К публикации")

    r = client.post(f"/news/{post.id}/approve", headers=auth_headers)
    assert r.status_code == 200, r.text
    assert r.json()["status"] == "published"
    # в БД статус тоже сменился
    session.refresh(post)
    assert post.status == "published"


def test_reject_news_transitions_status(client, auth_headers, session):
    post = _seed_pending(session, title="Отклонить")

    r = client.post(f"/news/{post.id}/reject", headers=auth_headers)
    assert r.status_code == 200, r.text
    assert r.json()["status"] == "rejected"

    session.refresh(post)
    assert post.status == "rejected"


def test_update_news(client, auth_headers):
    created = client.post(
        "/news",
        json={"title": "Старый заголовок", "body": "Текст"},
        headers=auth_headers,
    ).json()

    r = client.patch(
        f"/news/{created['id']}",
        json={"title": "Новый заголовок", "targets": ["site", "vk"]},
        headers=auth_headers,
    )
    assert r.status_code == 200, r.text
    assert r.json()["title"] == "Новый заголовок"
    assert r.json()["targets"] == ["site", "vk"]
    assert r.json()["body"] == "Текст"  # не изменялось
