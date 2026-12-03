"""Личная CRM: сохранённые контакты (люди) с заметками о них."""

import logging
from pathlib import Path

from fastapi import APIRouter, Depends, File, HTTPException, UploadFile, status
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device, Person
from ..schemas import PersonCreate, PersonOut, PersonUpdate
from ..services.storage import save_uploaded_image

router = APIRouter(prefix="/people", tags=["people"])

settings = get_settings()

audit_log = logging.getLogger("app.audit")


def _photos_dir() -> Path:
    d = Path(settings.CONTACTS_PHOTOS_DIR)
    d.mkdir(parents=True, exist_ok=True)
    return d


def _get_or_404(db: Session, person_id: int) -> Person:
    person = db.get(Person, person_id)
    if person is None:
        raise HTTPException(status_code=404, detail="Контакт не найден")
    return person


@router.get("", response_model=list[PersonOut])
def list_people(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[Person]:
    return db.query(Person).order_by(Person.name).all()


@router.post("", response_model=PersonOut, status_code=status.HTTP_201_CREATED)
def create_person(
    payload: PersonCreate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> Person:
    person = Person(**payload.model_dump())
    db.add(person)
    db.commit()
    db.refresh(person)
    audit_log.info("people.create person_id=%s device=%s(%s)", person.id, device.name, device.id)
    return person


@router.get("/{person_id}", response_model=PersonOut)
def get_person(
    person_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> Person:
    return _get_or_404(db, person_id)


@router.patch("/{person_id}", response_model=PersonOut)
def update_person(
    person_id: int,
    payload: PersonUpdate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> Person:
    person = _get_or_404(db, person_id)
    for key, value in payload.model_dump(exclude_unset=True).items():
        setattr(person, key, value)
    db.commit()
    db.refresh(person)
    audit_log.info("people.update person_id=%s device=%s(%s)", person_id, device.name, device.id)
    return person


@router.delete("/{person_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_person(
    person_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> None:
    person = _get_or_404(db, person_id)
    if person.photo_path:
        try:
            Path(person.photo_path).unlink(missing_ok=True)
        except OSError:
            pass
    audit_log.info("people.delete person_id=%s device=%s(%s)", person_id, device.name, device.id)
    db.delete(person)
    db.commit()


@router.post("/{person_id}/photo", response_model=PersonOut)
async def upload_photo(
    person_id: int,
    file: UploadFile = File(...),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> Person:
    person = _get_or_404(db, person_id)
    name = await save_uploaded_image(file, _photos_dir())
    if person.photo_path:
        try:
            Path(person.photo_path).unlink(missing_ok=True)
        except OSError:
            pass
    person.photo_path = f"uploads/contacts/{name}"
    db.commit()
    db.refresh(person)
    return person
