"""Загрузка/выгрузка документов голосового помощника (хранение на сервере)."""

import os
import uuid
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, UploadFile, File
from fastapi.responses import FileResponse
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device, Document

router = APIRouter(prefix="/documents", tags=["documents"])

settings = get_settings()
MAX_FILE_BYTES = 25 * 1024 * 1024  # 25 МБ


def _doc_dir() -> Path:
    d = Path(settings.DOCUMENTS_DIR).resolve()
    d.mkdir(parents=True, exist_ok=True)
    return d


@router.post("")
async def upload_document(
    file: UploadFile = File(...),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    data = await file.read()
    if not data:
        raise HTTPException(status_code=400, detail="Пустой файл")
    if len(data) > MAX_FILE_BYTES:
        raise HTTPException(status_code=413, detail="Файл слишком большой (макс. 25 МБ)")

    stored_name = f"{uuid.uuid4().hex}_{os.path.basename(file.filename or 'document')}"
    stored_path = _doc_dir() / stored_name
    stored_path.write_bytes(data)

    doc = Document(
        device_id=device.id,
        filename=file.filename or "document",
        mime_type=file.content_type or "application/octet-stream",
        size_bytes=len(data),
        stored_path=str(stored_path),
    )
    db.add(doc)
    db.commit()
    db.refresh(doc)
    return {"id": doc.id, "filename": doc.filename, "size_bytes": doc.size_bytes}


@router.get("")
def list_documents(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[dict]:
    docs = (
        db.query(Document)
        .filter(Document.device_id == device.id)
        .order_by(Document.created_at.desc())
        .all()
    )
    return [
        {"id": d.id, "filename": d.filename, "mime_type": d.mime_type, "size_bytes": d.size_bytes}
        for d in docs
    ]


@router.get("/{doc_id}")
def download_document(
    doc_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> FileResponse:
    doc = (
        db.query(Document)
        .filter(Document.id == doc_id, Document.device_id == device.id)
        .first()
    )
    if doc is None:
        raise HTTPException(status_code=404, detail="Документ не найден")
    if not os.path.isfile(doc.stored_path):
        raise HTTPException(status_code=404, detail="Файл отсутствует на сервере")
    return FileResponse(doc.stored_path, filename=doc.filename, media_type=doc.mime_type)


@router.delete("/{doc_id}")
def delete_document(
    doc_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    doc = (
        db.query(Document)
        .filter(Document.id == doc_id, Document.device_id == device.id)
        .first()
    )
    if doc is None:
        raise HTTPException(status_code=404, detail="Документ не найден")
    try:
        if os.path.isfile(doc.stored_path):
            os.remove(doc.stored_path)
    except OSError:
        pass
    db.delete(doc)
    db.commit()
    return {"ok": True}
