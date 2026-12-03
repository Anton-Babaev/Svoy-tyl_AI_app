"""Публикация черновиков контента на сайт по контракту (docs/contract.md)."""

import httpx
from sqlalchemy.orm import Session

from ..config import get_settings
from ..models import ContentDraft, ContentDraftImage, utcnow

settings = get_settings()

ENDPOINTS = {
    "event": "/api/events/",
    "project": "/api/projects/",
    "measure": "/api/support-measures/",
    "team": "/api/team/",
}

# Имя поля обложки на сайте зависит от типа контента
COVER_FIELD = {
    "event": "image",
    "project": "image",
    "measure": "image",
    "team": "photo",
}


def _read_image(img: ContentDraftImage) -> bytes | None:
    try:
        with open(img.file_path, "rb") as f:
            return f.read()
    except OSError:
        return None


def publish_draft(db: Session, draft: ContentDraft) -> dict:
    """Публикует черновик на сайт (маппинг payload → эндпоинт + фото)."""
    endpoint = ENDPOINTS.get(draft.content_type)
    if endpoint is None:
        raise ValueError(f"Неизвестный тип контента: {draft.content_type}")
    if not settings.SITE_API_URL or not settings.SITE_API_KEY:
        raise RuntimeError("SITE_API_URL/SITE_API_KEY не настроены")

    url = settings.SITE_API_URL.rstrip("/") + endpoint
    cover_field = COVER_FIELD.get(draft.content_type, "image")

    images = (
        db.query(ContentDraftImage)
        .filter(ContentDraftImage.draft_id == draft.id)
        .order_by(ContentDraftImage.order)
        .all()
    )

    files: list = []  # [(поле, (имя, байты, content-type))]
    gallery_idx = 0
    for img in images:
        data = _read_image(img)
        if data is None:
            continue
        if img.is_cover:
            files.append((cover_field, ("cover.jpg", data, "image/jpeg")))
        else:
            files.append(("images", (f"gallery_{gallery_idx}.jpg", data, "image/jpeg")))
            gallery_idx += 1

    with httpx.Client(timeout=30.0) as client:
        resp = client.post(
            url,
            data=draft.payload,
            files=files,
            headers={"Authorization": f"Bearer {settings.SITE_API_KEY}"},
        )
        resp.raise_for_status()
        result = resp.json()

    if not result.get("ok"):
        raise RuntimeError(result.get("error", "Ошибка публикации на сайт"))

    draft.status = "published"
    draft.published_at = utcnow()
    db.commit()
    db.refresh(draft)
    return {"ok": True, "site_id": result.get("id")}
