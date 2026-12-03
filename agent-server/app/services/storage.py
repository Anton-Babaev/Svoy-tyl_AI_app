"""Загрузка и валидация изображений (новости/контент).

Безопасная запись файла:
- ограничение размера (до чтения в память);
- проверка сигнатуры (magic bytes) — принимаем только растровые форматы
  (jpg/png/gif/webp), что исключает загрузку HTML/SVG/PHP и XSS через раздачу;
- имя файла генерируется как uuid + расширение из сигнатуры (исключает
  path traversal и подмену типа по имени).
"""

import uuid
from pathlib import Path

from fastapi import HTTPException, UploadFile

MAX_IMAGE_BYTES = 10 * 1024 * 1024  # 10 МБ

_SIGNATURES: list[tuple[bytes, str]] = [
    (b"\xff\xd8\xff", ".jpg"),
    (b"\x89PNG\r\n\x1a\n", ".png"),
    (b"GIF8", ".gif"),
]


def _sniff_ext(data: bytes) -> str | None:
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return ".webp"
    for sig, ext in _SIGNATURES:
        if data.startswith(sig):
            return ext
    return None


async def _read_limited(file: UploadFile, limit: int) -> bytes:
    data = await file.read(limit + 1)
    if len(data) > limit:
        raise HTTPException(status_code=413, detail="Файл слишком большой")
    return data


async def save_uploaded_image(file: UploadFile, upload_dir: Path) -> str:
    """Сохраняет загруженный файл как изображение и возвращает имя файла."""
    data = await _read_limited(file, MAX_IMAGE_BYTES)
    ext = _sniff_ext(data)
    if ext is None:
        raise HTTPException(
            status_code=415,
            detail="Файл не является поддерживаемым изображением (jpg/png/gif/webp)",
        )
    name = f"{uuid.uuid4().hex}{ext}"
    upload_dir.mkdir(parents=True, exist_ok=True)
    (upload_dir / name).write_bytes(data)
    return name
