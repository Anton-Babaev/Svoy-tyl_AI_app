"""Распознавание речи (push-to-talk) через Yandex SpeechKit.

Ключ Yandex хранится только на сервере (env YANDEX_SPEECHKIT_API_KEY),
в приложение не попадает. Включён режим литературной нормализации
(literature_text=True) — заглавные буквы и пунктуация.
"""

import base64
import logging

import httpx
from fastapi import APIRouter, File, HTTPException, UploadFile

from ..config import get_settings

logger = logging.getLogger(__name__)

router = APIRouter(tags=["speech"])

YANDEX_STT_URL = "https://stt.api.cloud.yandex.net/speech/v1/stt:recognize"
MAX_AUDIO_BYTES = 10 * 1024 * 1024  # 10 МБ (~5 минут PCM 16 кГц моно)


@router.post("/transcribe")
async def transcribe(file: UploadFile = File(...)) -> dict[str, str]:
    """Принимает WAV/OGG/MP3 и возвращает распознанный текст с пунктуацией."""
    settings = get_settings()
    if not settings.YANDEX_SPEECHKIT_API_KEY:
        raise HTTPException(
            status_code=503,
            detail="Распознавание речи не настроено (нет YANDEX_SPEECHKIT_API_KEY)",
        )

    audio = await file.read()
    if not audio:
        raise HTTPException(status_code=400, detail="Пустой аудиофайл")
    if len(audio) > MAX_AUDIO_BYTES:
        raise HTTPException(status_code=413, detail="Аудиофайл слишком большой")

    body = {
        "config": {
            "specification": {
                "languageCode": "ru-RU",
                "model": "general",
                "literature_text": True,
            }
        },
        "audio": {"content": base64.b64encode(audio).decode("ascii")},
    }
    headers = {"Authorization": f"Api-Key {settings.YANDEX_SPEECHKIT_API_KEY}"}
    if settings.YANDEX_SPEECHKIT_FOLDER_ID:
        headers["x-folder-id"] = settings.YANDEX_SPEECHKIT_FOLDER_ID

    try:
        async with httpx.AsyncClient(timeout=40.0) as client:
            resp = await client.post(YANDEX_STT_URL, json=body, headers=headers)
    except httpx.HTTPError as exc:
        logger.warning("Yandex STT request failed: %s", exc)
        raise HTTPException(status_code=502, detail="Ошибка связи с сервисом распознавания")

    if resp.status_code != 200:
        logger.warning("Yandex STT status %s: %s", resp.status_code, resp.text[:500])
        raise HTTPException(status_code=502, detail="Сервис распознавания вернул ошибку")

    try:
        data = resp.json()
    except ValueError:
        raise HTTPException(status_code=502, detail="Некорректный ответ сервиса распознавания")

    return {"text": (data.get("result") or "").strip()}
