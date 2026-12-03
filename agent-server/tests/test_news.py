"""Тесты новостей: создание, pending, approve, reject, правка."""

from unittest.mock import MagicMock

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


def _mock_site_ok(monkeypatch, ok=True, news_id=7):
    """Мокает HTTP-клиент коннектора «site»: успех или ошибка публикации."""
    def _factory(**kw):
        c = MagicMock()
        c.__enter__.return_value = c
        r = MagicMock()
        r.json.return_value = {"ok": ok, "id": news_id} if ok else {"ok": False, "error": "boom"}
        r.raise_for_status = MagicMock()
        c.post.return_value = r
        return c
    monkeypatch.setattr("app.services.social.site.httpx.Client", _factory)


def test_approve_news_transitions_status(client, auth_headers, session, monkeypatch):
    post = _seed_pending(session, title="К публикации")
    _mock_site_ok(monkeypatch)

    r = client.post(f"/news/{post.id}/approve", headers=auth_headers)
    assert r.status_code == 200, r.text
    assert r.json()["status"] == "published"
    # в БД статус тоже сменился
    session.refresh(post)
    assert post.status == "published"


def test_approve_is_idempotent(client, auth_headers, session, monkeypatch):
    """Повторный approve уже опубликованной новости даёт 409 (защита от двойной публикации)."""
    post = _seed_pending(session, title="Двойной approve")
    _mock_site_ok(monkeypatch)

    r1 = client.post(f"/news/{post.id}/approve", headers=auth_headers)
    assert r1.status_code == 200, r1.text
    r2 = client.post(f"/news/{post.id}/approve", headers=auth_headers)
    assert r2.status_code == 409


def test_retry_news_after_failure(client, auth_headers, session, monkeypatch):
    """При провале публикации статус failed, а retry повторяет и доводит до published."""
    post = _seed_pending(session, title="С ретраем")

    _mock_site_ok(monkeypatch, ok=False)
    r1 = client.post(f"/news/{post.id}/approve", headers=auth_headers)
    assert r1.status_code == 200, r1.text
    assert r1.json()["status"] == "failed"

    _mock_site_ok(monkeypatch, ok=True)
    r2 = client.post(f"/news/{post.id}/retry", headers=auth_headers)
    assert r2.status_code == 200, r2.text
    assert r2.json()["status"] == "published"


def test_upload_rejects_non_image(client, auth_headers, session):
    """Загрузка HTML/SVG должна быть отклонена (415) — защита от XSS через раздачу."""
    post = _seed_pending(session)
    r = client.post(
        f"/news/{post.id}/images",
        files={"file": ("evil.svg", b"<svg onload=alert(1)>", "image/svg+xml")},
        headers=auth_headers,
    )
    assert r.status_code == 415, r.text


def test_upload_accepts_valid_png(client, auth_headers, session):
    """Корректная PNG-сигнатура принимается и сохраняется с расширением .png."""
    post = _seed_pending(session)
    png = b"\x89PNG\r\n\x1a\n" + b"fake-png-body"
    r = client.post(
        f"/news/{post.id}/images",
        files={"file": ("a.png", png, "image/png")},
        headers=auth_headers,
    )
    assert r.status_code == 201, r.text
    assert r.json()["file_path"].endswith(".png")


def test_rutube_url_normalized_to_iframe(session):
    """/ссылка на Rutube оборачивается в iframe при создании новости."""
    from app.services.news import create_news_post

    post = create_news_post(session, title="x", body="y", rutube_iframe="https://rutube.ru/video/abc/")
    assert "<iframe" in post.rutube_iframe
    assert "https://rutube.ru/video/abc/" in post.rutube_iframe


def test_delete_news(client, auth_headers, session):
    """Новость можно удалить через DELETE /news/{id}."""
    from app.services.news import create_news_post

    post = create_news_post(session, title="Удалить", body="x", status="pending_approval")
    r = client.delete(f"/news/{post.id}", headers=auth_headers)
    assert r.status_code == 204
    assert client.get(f"/news/{post.id}", headers=auth_headers).status_code == 404


def test_attention_news(client, auth_headers, session):
    """/news/attention возвращает только partial/failed, без pending."""
    from app.services.news import create_news_post

    create_news_post(session, title="Провал", body="x", targets=["site"], status="failed")
    create_news_post(session, title="Частично", body="x", targets=["site"], status="partial")
    create_news_post(session, title="Ждёт", body="x", targets=["site"], status="pending_approval")

    r = client.get("/news/attention", headers=auth_headers)
    assert r.status_code == 200
    titles = {n["title"] for n in r.json()}
    assert titles == {"Провал", "Частично"}


def test_upload_rejects_oversize(client, auth_headers, session, monkeypatch):
    """Файл больше лимита отклоняется (413) ещё до разбора содержимого."""
    from app.services import storage

    monkeypatch.setattr(storage, "MAX_IMAGE_BYTES", 10)
    post = _seed_pending(session)
    r = client.post(
        f"/news/{post.id}/images",
        files={"file": ("big.png", b"\x89PNG\r\n\x1a\n" + b"x" * 64, "image/png")},
        headers=auth_headers,
    )
    assert r.status_code == 413, r.text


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
