"""Эндпоинты черновиков контента (согласование + публикация + фото)."""

import logging
from pathlib import Path

from fastapi import APIRouter, Depends, File, Form, HTTPException, Query, UploadFile, status
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import ContentDraft, ContentDraftImage, Device
from ..schemas import ContentDraftCreate, ContentDraftOut, ContentDraftUpdate, NewsImageOut
from ..services import site_publish
from ..services.storage import save_uploaded_image

router = APIRouter(prefix="/content", tags=["content"])

settings = get_settings()

log = logging.getLogger(__name__)


def _get_or_404(db: Session, draft_id: int) -> ContentDraft:
    draft = db.get(ContentDraft, draft_id)
    if draft is None:
        raise HTTPException(status_code=404, detail="Черновик не найден")
    return draft


@router.get("", response_model=list[ContentDraftOut])
def list_drafts(
    status_filter: str | None = Query(default=None, alias="status"),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[ContentDraft]:
    q = db.query(ContentDraft)
    if status_filter:
        q = q.filter(ContentDraft.status == status_filter)
    return q.order_by(ContentDraft.created_at.desc()).all()


@router.get("/pending", response_model=list[ContentDraftOut])
def pending_drafts(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[ContentDraft]:
    return (
        db.query(ContentDraft)
        .filter(ContentDraft.status == "pending_approval")
        .order_by(ContentDraft.created_at.desc())
        .all()
    )


@router.post("", response_model=ContentDraftOut, status_code=201)
def create_draft(
    payload: ContentDraftCreate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraft:
    """Ручное создание черновика контента (мероприятие/проект/мера/человек)."""
    draft = ContentDraft(
        content_type=payload.content_type,
        title=payload.title,
        payload=payload.payload,
        status="pending_approval",
    )
    db.add(draft)
    db.commit()
    db.refresh(draft)
    return draft


@router.patch("/{draft_id}", response_model=ContentDraftOut)
def update_draft(
    draft_id: int,
    payload: ContentDraftUpdate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraft:
    draft = _get_or_404(db, draft_id)
    if draft.status in ("published", "rejected"):
        raise HTTPException(status_code=409, detail="Опубликованный/отклонённый черновик нельзя менять")
    if payload.title is not None:
        draft.title = payload.title
    if payload.payload is not None:
        draft.payload = payload.payload
    db.commit()
    db.refresh(draft)
    return draft


@router.post("/{draft_id}/approve", response_model=ContentDraftOut)
def approve_draft(
    draft_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraft:
    draft = _get_or_404(db, draft_id)
    if draft.status != "pending_approval":
        raise HTTPException(status_code=409, detail="Черновик не ожидает подтверждения")
    try:
        site_publish.publish_draft(db, draft)
    except Exception:  # noqa: BLE001
        # Детали ошибки — только в серверный лог, наружу generic-сообщение.
        log.exception("Публикация черновика не удалась (draft_id=%s)", draft_id)
        raise HTTPException(status_code=502, detail="Ошибка публикации на сайт")
    return draft


@router.post("/{draft_id}/reject", response_model=ContentDraftOut)
def reject_draft(
    draft_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraft:
    draft = _get_or_404(db, draft_id)
    if draft.status != "pending_approval":
        raise HTTPException(status_code=409, detail="Черновик не ожидает подтверждения")
    draft.status = "rejected"
    db.commit()
    db.refresh(draft)
    return draft


# ---------------------------------------------------------------------------
# Фотографии черновика (обложка + галерея)
# ---------------------------------------------------------------------------
@router.get("/{draft_id}/images", response_model=list[NewsImageOut])
def list_images(
    draft_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[ContentDraftImage]:
    _get_or_404(db, draft_id)
    return (
        db.query(ContentDraftImage)
        .filter(ContentDraftImage.draft_id == draft_id)
        .order_by(ContentDraftImage.order)
        .all()
    )


@router.post("/{draft_id}/images", response_model=NewsImageOut, status_code=status.HTTP_201_CREATED)
async def upload_image(
    draft_id: int,
    file: UploadFile = File(...),
    is_cover: bool = Form(False),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraftImage:
    draft = _get_or_404(db, draft_id)
    if draft.status in ("published", "rejected"):
        raise HTTPException(status_code=409, detail="Опубликованный/отклонённый черновик нельзя менять")

    existing = db.query(ContentDraftImage).filter(ContentDraftImage.draft_id == draft_id).count()
    if existing >= 5:
        raise HTTPException(status_code=409, detail="Максимум 5 фото")

    upload_dir = Path(settings.NEWS_IMAGES_DIR)
    name = await save_uploaded_image(file, upload_dir)
    dest = upload_dir / name

    make_cover = is_cover or existing == 0
    img = ContentDraftImage(draft_id=draft_id, file_path=str(dest), is_cover=make_cover, order=existing + 1)
    if make_cover:
        db.query(ContentDraftImage).filter(ContentDraftImage.draft_id == draft_id).update({"is_cover": False})
    db.add(img)
    db.commit()
    db.refresh(img)
    return img


@router.patch("/{draft_id}/images/{image_id}/cover", response_model=NewsImageOut)
def set_cover(
    draft_id: int,
    image_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContentDraftImage:
    img = db.get(ContentDraftImage, image_id)
    if img is None or img.draft_id != draft_id:
        raise HTTPException(status_code=404, detail="Изображение не найдено")
    db.query(ContentDraftImage).filter(ContentDraftImage.draft_id == draft_id).update({"is_cover": False})
    img.is_cover = True
    db.commit()
    db.refresh(img)
    return img
