"""Регистрация устройства и проверка авторизации."""

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import Device
from ..schemas import DeviceOut, DeviceRegister, TokenOut
from ..security import generate_device_token, hash_token

router = APIRouter(prefix="/auth", tags=["auth"])

settings = get_settings()


@router.post("/register", response_model=TokenOut, status_code=status.HTTP_201_CREATED)
def register_device(payload: DeviceRegister, db: Session = Depends(get_db)) -> TokenOut:
    """Первичная регистрация устройства по коду из .env (REGISTRATION_CODE)."""
    if not settings.REGISTRATION_CODE:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Регистрация отключена: REGISTRATION_CODE не настроен на сервере.",
        )
    # Сравнение с постоянным временем для защиты от перебора по таймингу
    if not _const_compare(payload.registration_code, settings.REGISTRATION_CODE):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Неверный код регистрации.",
        )

    token = generate_device_token()
    device = Device(name=payload.name, token_hash=hash_token(token))
    db.add(device)
    db.commit()
    db.refresh(device)
    return TokenOut(device=DeviceOut.model_validate(device), token=token)


@router.get("/me", response_model=DeviceOut)
def me(device: Device = Depends(get_current_device)) -> Device:
    return device


def _const_compare(a: str, b: str) -> bool:
    """Сравнение строк с защитой от timing-атаки."""
    import hmac

    return hmac.compare_digest(a.encode("utf-8"), b.encode("utf-8"))
