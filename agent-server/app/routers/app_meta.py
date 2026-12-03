"""Метаданные приложения: версия для автообновления APK."""

import hashlib
from functools import lru_cache
from pathlib import Path

from fastapi import APIRouter

from ..config import get_settings

router = APIRouter(prefix="/app", tags=["app"])


@lru_cache(maxsize=1)
def _apk_sha256(apk_path: str) -> str:
    """SHA-256 APK-файла (кэшируется; сбрасывается при рестарте после деплоя)."""
    try:
        return hashlib.sha256(Path(apk_path).read_bytes()).hexdigest()
    except OSError:
        return ""


@router.get("/latest")
def latest_version() -> dict:
    """Последняя доступная версия APK (для проверки обновлений в приложении)."""
    settings = get_settings()
    apk_path = Path(settings.APK_DIR) / "svoy-tyl.apk"
    return {
        "version_code": settings.LATEST_APP_VERSION_CODE,
        "version_name": settings.LATEST_APP_VERSION_NAME,
        "apk_url": f"{settings.PUBLIC_BASE_URL.rstrip('/')}/uploads/apk/svoy-tyl.apk",
        "apk_sha256": _apk_sha256(str(apk_path)),
    }
