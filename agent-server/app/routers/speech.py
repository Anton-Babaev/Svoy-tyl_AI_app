"""Распознавание речи (push-to-talk) через Yandex SpeechKit (API v1, синхронный).

Yandex API v1 не умеет добавлять пунктуацию (это только v2/v3 с Object Storage),
поэтому после распознавания текст проходит «корректора» через DeepSeek:
расставляем знаки препинания и заглавные буквы, не меняя слова.
"""

import logging

import httpx
from fastapi import APIRouter, File, HTTPException, UploadFile

from ..config import get_settings

logger = logging.getLogger(__name__)

router = APIRouter(tags=["speech"])

YANDEX_STT_URL = "https://stt.api.cloud.yandex.net/speech/v1/stt:recognize"
MAX_AUDIO_BYTES = 10 * 1024 * 1024
MAX_PCM_BYTES = 29 * 32000  # ~29 c при 16 кГц / моно / 16 бит (лимит API v1 — 30 c)

PUNCT_SYSTEM = (
    "Ты — корректор русской речи. Расставь знаки препинания и заглавные буквы, "
    "не меняя слова, порядок слов и смысл. Верни ТОЛЬКО исправленный текст, "
    "без пояснений, без кавычек и без markdown."
)


def _to_pcm(audio: bytes) -> bytes:
    """Убирает WAV-заголовок: API v1 с format=lpcm ждёт LPCM без заголовка."""
    if len(audio) > 12 and audio[:4] == b"RIFF" and audio[8:12] == b"WAVE":
        pos = 12
        while pos + 8 <= len(audio):
            chunk_id = audio[pos : pos + 4]
            chunk_size = int.from_bytes(audio[pos + 4 : pos + 8], "little")
            if chunk_id == b"data":
                return audio[pos + 8 : pos + 8 + chunk_size]
            pos += 8 + chunk_size
    return audio


async def _yandex_stt(pcm: bytes) -> str:
    settings = get_settings()
    params = {
        "lang": "ru-RU",
        "topic": "general",
        "format": "lpcm",
        "sampleRateHertz": "16000",
    }
    headers = {"Authorization": f"Api-Key {settings.YANDEX_SPEECHKIT_API_KEY}"}
    if settings.YANDEX_SPEECHKIT_FOLDER_ID:
        headers["x-folder-id"] = settings.YANDEX_SPEECHKIT_FOLDER_ID
    try:
        async with httpx.AsyncClient(timeout=40.0) as client:
            resp = await client.post(YANDEX_STT_URL, params=params, content=pcm, headers=headers)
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
    if data.get("error_code"):
        logger.warning("Yandex STT error %s: %s", data.get("error_code"), data.get("error_message"))
        raise HTTPException(status_code=502, detail="Сервис распознавания вернул ошибку")
    return (data.get("result") or "").strip()


async def _punctuate(text: str) -> str:
    """Расставляет пунктуацию/заглавные через DeepSeek. При сбое — исходный текст."""
    settings = get_settings()
    if not text or not settings.DEEPSEEK_API_KEY:
        return text
    try:
        async with httpx.AsyncClient(timeout=20.0) as client:
            resp = await client.post(
                f"{settings.DEEPSEEK_BASE_URL}/chat/completions",
                headers={"Authorization": f"Bearer {settings.DEEPSEEK_API_KEY}"},
                json={
                    "model": settings.DEEPSEEK_MODEL,
                    "messages": [
                        {"role": "system", "content": PUNCT_SYSTEM},
                        {"role": "user", "content": text},
                    ],
                    "temperature": 0,
                    "max_tokens": 800,
                },
            )
        if resp.status_code != 200:
            logger.warning("DeepSeek punctuation status %s", resp.status_code)
            return text
        data = resp.json()
        corrected = (
            data.get("choices", [{}])[0].get("message", {}).get("content") or ""
        ).strip()
        # на случай, если модель обернула в кавычки
        if len(corrected) >= 2 and corrected[0] == corrected[-1] and corrected[0] in ('"', "«", "'"):
            corrected = corrected[1:-1].strip()
        return corrected or text
    except Exception as exc:  # noqa: BLE001
        logger.warning("DeepSeek punctuation failed: %s", exc)
        return text


@router.post("/transcribe")
async def transcribe(file: UploadFile = File(...)) -> dict[str, str]:
    """Принимает WAV и возвращает распознанный текст с пунктуацией."""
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

    pcm = _to_pcm(audio)
    if len(pcm) > MAX_PCM_BYTES:
        raise HTTPException(
            status_code=413,
            detail="Слишком длинная запись (макс. ~30 секунд за раз)",
        )

    raw = await _yandex_stt(pcm)
    text = await _punctuate(raw)
    return {"text": text}
