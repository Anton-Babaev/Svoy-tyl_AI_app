"""FastAPI-зависимости (авторизация устройств и пр.)."""

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.orm import Session

from .database import get_db
from .models import Device, utcnow
from .security import hash_token

_bearer = HTTPBearer(auto_error=False)


def get_current_device(
    credentials: HTTPAuthorizationCredentials | None = Depends(_bearer),
    db: Session = Depends(get_db),
) -> Device:
    """Проверяет Bearer-токен устройства и возвращает устройство."""
    if credentials is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Требуется авторизация",
            headers={"WWW-Authenticate": "Bearer"},
        )
    device = (
        db.query(Device)
        .filter(
            Device.token_hash == hash_token(credentials.credentials),
            Device.enabled.is_(True),
        )
        .first()
    )
    if device is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Неверный или отключённый токен",
            headers={"WWW-Authenticate": "Bearer"},
        )
    device.last_seen_at = utcnow()
    db.commit()
    return device
