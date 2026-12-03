"""Метаданные приложения: версия для автообновления APK."""

from fastapi import APIRouter

from ..config import get_settings

router = APIRouter(prefix="/app", tags=["app"])


@router.get("/latest")
def latest_version() -> dict:
    """Последняя доступная версия APK (для проверки обновлений в приложении)."""
    settings = get_settings()
    return {
        "version_code": settings.LATEST_APP_VERSION_CODE,
        "version_name": settings.LATEST_APP_VERSION_NAME,
        "apk_url": f"{settings.PUBLIC_BASE_URL.rstrip('/')}/uploads/apk/svoy-tyl.apk",
    }
