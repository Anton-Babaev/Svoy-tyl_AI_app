"""Бэкап контактов: загрузка (шифрование на сервере), список, скачивание.

Контакты приходят с телефона по HTTPS (JSON), сервер шифрует их Fernet-ключом
и хранит зашифрованный файл + метаданные в БД. Скачивание расшифровывает.
"""

import hashlib
import json
import logging
import time
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.responses import JSONResponse
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import ContactBackup, Device
from ..schemas import ContactBackupIn, ContactBackupOut
from ..security import decrypt_bytes, encrypt_bytes

router = APIRouter(prefix="/contacts", tags=["contacts"])

settings = get_settings()

audit_log = logging.getLogger("app.audit")


def _backup_dir() -> Path:
    d = Path(settings.CONTACTS_BACKUP_DIR)
    d.mkdir(parents=True, exist_ok=True)
    return d


def _get_or_404(db: Session, backup_id: int) -> ContactBackup:
    record = db.get(ContactBackup, backup_id)
    if record is None:
        raise HTTPException(status_code=404, detail="Бэкап не найден")
    return record


@router.post("/backup", response_model=ContactBackupOut, status_code=status.HTTP_201_CREATED)
def create_backup(
    payload: ContactBackupIn,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> ContactBackup:
    plain = json.dumps(payload.contacts, ensure_ascii=False).encode("utf-8")
    encrypted = encrypt_bytes(plain)
    sha = hashlib.sha256(encrypted).hexdigest()
    filename = f"contacts_{int(time.time())}_{sha[:8]}.enc"
    (_backup_dir() / filename).write_bytes(encrypted)

    record = ContactBackup(
        filename=filename,
        contact_count=len(payload.contacts),
        sha256=sha,
        size_bytes=len(encrypted),
    )
    db.add(record)
    db.commit()
    db.refresh(record)
    return record


@router.get("/backup", response_model=list[ContactBackupOut])
def list_backups(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[ContactBackup]:
    return db.query(ContactBackup).order_by(ContactBackup.created_at.desc()).all()


@router.get("/backup/{backup_id}")
def download_backup(
    backup_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> JSONResponse:
    record = _get_or_404(db, backup_id)
    path = _backup_dir() / record.filename
    if not path.exists():
        raise HTTPException(status_code=410, detail="Файл бэкапа отсутствует на диске")
    encrypted = path.read_bytes()
    plain = decrypt_bytes(encrypted)
    contacts = json.loads(plain.decode("utf-8"))
    return JSONResponse(content={"id": record.id, "created_at": record.created_at.isoformat(), "contacts": contacts})


@router.delete("/backup/{backup_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_backup(
    backup_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> None:
    record = _get_or_404(db, backup_id)
    audit_log.info(
        "contacts.delete_backup backup_id=%s device=%s(%s)",
        backup_id, device.name, device.id,
    )
    path = _backup_dir() / record.filename
    if path.exists():
        path.unlink()
    db.delete(record)
    db.commit()
