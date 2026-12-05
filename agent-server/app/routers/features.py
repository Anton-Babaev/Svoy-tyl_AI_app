"""Раздел «Фичи»: запросы на доработку/исправление приложения."""

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from ..database import get_db
from ..deps import get_current_device
from ..models import Device, FeatureRequest

router = APIRouter(prefix="/features", tags=["features"])


class FeatureIn(BaseModel):
    category: str = Field(default="feature", pattern="^(bug|feature|improvement)$")
    title: str = Field(min_length=1, max_length=255)
    description: str = ""
    priority: str = Field(default="medium", pattern="^(high|medium|low)$")


def _out(f: FeatureRequest) -> dict:
    return {
        "id": f.id,
        "category": f.category,
        "title": f.title,
        "description": f.description,
        "priority": f.priority,
        "status": f.status,
        "created_at": f.created_at.isoformat() if f.created_at else None,
    }


@router.post("")
def create_feature(
    payload: FeatureIn,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    f = FeatureRequest(
        device_id=device.id,
        category=payload.category,
        title=payload.title.strip(),
        description=payload.description.strip(),
        priority=payload.priority,
    )
    db.add(f)
    db.commit()
    db.refresh(f)
    return _out(f)


@router.get("")
def list_features(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[dict]:
    rows = (
        db.query(FeatureRequest)
        .filter(FeatureRequest.device_id == device.id)
        .order_by(FeatureRequest.created_at.desc())
        .all()
    )
    return [_out(f) for f in rows]


@router.delete("/{feature_id}")
def delete_feature(
    feature_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    f = (
        db.query(FeatureRequest)
        .filter(FeatureRequest.id == feature_id, FeatureRequest.device_id == device.id)
        .first()
    )
    if f is None:
        raise HTTPException(status_code=404, detail="Запрос не найден")
    db.delete(f)
    db.commit()
    return {"ok": True}
