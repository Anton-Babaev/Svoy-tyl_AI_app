"""Эндпоинты новостей (создание, просмотр, согласование, публикация, фото)."""

import logging
from pathlib import Path

from fastapi import APIRouter, Depends, File, Form, HTTPException, Query, UploadFile, status
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device, NewsImage, NewsPost
from ..schemas import NewsCreate, NewsImageOut, NewsOut, NewsUpdate
from ..services import news as news_service
from ..services.storage import save_uploaded_image

router = APIRouter(prefix="/news", tags=["news"])

settings = get_settings()

audit_log = logging.getLogger("app.audit")


def _get_or_404(db: Session, news_id: int) -> NewsPost:
    post = db.get(NewsPost, news_id)
    if post is None:
        raise HTTPException(status_code=404, detail="Новость не найдена")
    return post


@router.get("", response_model=list[NewsOut])
def list_news(
    status_filter: str | None = Query(default=None, alias="status"),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[NewsPost]:
    q = db.query(NewsPost)
    if status_filter:
        q = q.filter(NewsPost.status == status_filter)
    return q.order_by(NewsPost.created_at.desc()).all()


@router.get("/pending", response_model=list[NewsOut])
def pending_news(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[NewsPost]:
    """Новости, ожидающие подтверждения пользователя (показываются как превью в приложении)."""
    return (
        db.query(NewsPost)
        .filter(NewsPost.status == "pending_approval")
        .order_by(NewsPost.created_at.desc())
        .all()
    )


@router.get("/attention", response_model=list[NewsOut])
def attention_news(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[NewsPost]:
    """Новости, требующие внимания: частично опубликованы или публикация провалилась."""
    return (
        db.query(NewsPost)
        .filter(NewsPost.status.in_(["partial", "failed"]))
        .order_by(NewsPost.created_at.desc())
        .all()
    )


@router.get("/{news_id}", response_model=NewsOut)
def get_news(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    return _get_or_404(db, news_id)


@router.post("", response_model=NewsOut, status_code=status.HTTP_201_CREATED)
def create_news(
    payload: NewsCreate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    return news_service.create_news_post(
        db,
        source_kind=payload.source_kind,
        title=payload.title,
        body=payload.body,
        short_text=payload.short_text,
        link=payload.link,
        vk_video_url=payload.vk_video_url,
        rutube_iframe=payload.rutube_iframe,
        targets=payload.targets,
        source_url=payload.source_url,
        image_url=payload.image_url,
        status="pending_approval",
    )


@router.patch("/{news_id}", response_model=NewsOut)
def update_news(
    news_id: int,
    payload: NewsUpdate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    post = _get_or_404(db, news_id)
    if post.status in ("published", "rejected"):
        raise HTTPException(status_code=409, detail="Опубликованную/отклонённую новость нельзя редактировать")
    for key, value in payload.model_dump(exclude_unset=True).items():
        setattr(post, key, value)
    db.commit()
    db.refresh(post)
    return post


@router.post("/{news_id}/approve", response_model=NewsOut)
def approve_news(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    post = _get_or_404(db, news_id)
    # Оптимистичная блокировка: только один одновременный approve переведёт
    # статус pending_approval → approved, остальные получат 409 (защита от
    # двойной публикации при гонке).
    updated = (
        db.query(NewsPost)
        .filter(NewsPost.id == news_id, NewsPost.status == "pending_approval")
        .update({"status": "approved"}, synchronize_session=False)
    )
    if updated != 1:
        db.rollback()
        raise HTTPException(status_code=409, detail="Новость не ожидает подтверждения")
    db.commit()
    db.refresh(post)
    audit_log.info("news.approve news_id=%s device=%s(%s)", news_id, device.name, device.id)
    return news_service.publish_news(db, post)


@router.post("/{news_id}/retry", response_model=NewsOut)
def retry_news(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    """Повторная публикация неудавшихся целей (status == partial|failed)."""
    post = _get_or_404(db, news_id)
    if post.status not in ("partial", "failed"):
        raise HTTPException(status_code=409, detail="Новость не требует повторной публикации")
    audit_log.info("news.retry news_id=%s device=%s(%s)", news_id, device.name, device.id)
    return news_service.publish_news(db, post)


@router.post("/{news_id}/reject", response_model=NewsOut)
def reject_news(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsPost:
    post = _get_or_404(db, news_id)
    if post.status != "pending_approval":
        raise HTTPException(status_code=409, detail="Новость не ожидает подтверждения")
    audit_log.info("news.reject news_id=%s device=%s(%s)", news_id, device.name, device.id)
    return news_service.set_status(db, post, "rejected")


@router.delete("/{news_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_news(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> None:
    """Удаляет новость и файлы её изображений."""
    post = _get_or_404(db, news_id)
    for img in db.query(NewsImage).filter(NewsImage.news_id == news_id).all():
        try:
            Path(img.file_path).unlink(missing_ok=True)
        except OSError:
            pass
    audit_log.info("news.delete news_id=%s device=%s(%s)", news_id, device.name, device.id)
    db.delete(post)
    db.commit()


# ---------------------------------------------------------------------------
# Фотографии новости (галерея, до 5)
# ---------------------------------------------------------------------------
@router.get("/{news_id}/images", response_model=list[NewsImageOut])
def list_images(
    news_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[NewsImage]:
    _get_or_404(db, news_id)
    return db.query(NewsImage).filter(NewsImage.news_id == news_id).order_by(NewsImage.order).all()


@router.post("/{news_id}/images", response_model=NewsImageOut, status_code=status.HTTP_201_CREATED)
async def upload_image(
    news_id: int,
    file: UploadFile = File(...),
    is_cover: bool = Form(False),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsImage:
    post = _get_or_404(db, news_id)
    if post.status in ("published", "rejected"):
        raise HTTPException(status_code=409, detail="Опубликованную/отклонённую новость нельзя менять")

    existing = db.query(NewsImage).filter(NewsImage.news_id == news_id).count()
    if existing >= 5:
        raise HTTPException(status_code=409, detail="Максимум 5 фото на новость")

    upload_dir = Path(settings.NEWS_IMAGES_DIR)
    name = await save_uploaded_image(file, upload_dir)
    dest = upload_dir / name

    # Первое фото автоматически становится обложкой (если явно не передано is_cover)
    make_cover = is_cover or existing == 0
    img = NewsImage(news_id=news_id, file_path=str(dest), is_cover=make_cover, order=existing + 1)
    if make_cover:
        db.query(NewsImage).filter(NewsImage.news_id == news_id).update({"is_cover": False})
    db.add(img)
    db.commit()
    db.refresh(img)
    return img


@router.patch("/{news_id}/images/{image_id}/cover", response_model=NewsImageOut)
def set_cover(
    news_id: int,
    image_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> NewsImage:
    img = db.get(NewsImage, image_id)
    if img is None or img.news_id != news_id:
        raise HTTPException(status_code=404, detail="Изображение не найдено")
    db.query(NewsImage).filter(NewsImage.news_id == news_id).update({"is_cover": False})
    img.is_cover = True
    db.commit()
    db.refresh(img)
    return img
