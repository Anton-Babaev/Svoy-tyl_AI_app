"""Безопасность: хэширование токенов, шифрование Fernet."""

import hashlib
import secrets

from cryptography.fernet import Fernet

from .config import get_settings

settings = get_settings()


# ---------------------------------------------------------------
# Токены устройств
# ---------------------------------------------------------------
def generate_device_token() -> str:
    """Случайный токен устройства (показывается один раз, храним только хэш)."""
    return secrets.token_urlsafe(32)


def hash_token(token: str) -> str:
    """SHA-256 хэш токена для хранения в БД."""
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


# ---------------------------------------------------------------
# Шифрование Fernet (токены соцсетей, бэкапы контактов)
# ---------------------------------------------------------------
def _fernet() -> Fernet:
    if not settings.FERNET_KEY:
        raise RuntimeError("FERNET_KEY не настроен. Сгенерируйте ключ и положите в .env.")
    return Fernet(settings.FERNET_KEY.encode("utf-8"))


def encrypt_text(plaintext: str) -> str:
    return _fernet().encrypt(plaintext.encode("utf-8")).decode("utf-8")


def decrypt_text(token: str) -> str:
    return _fernet().decrypt(token.encode("utf-8")).decode("utf-8")


def encrypt_bytes(data: bytes) -> bytes:
    return _fernet().encrypt(data)


def decrypt_bytes(data: bytes) -> bytes:
    return _fernet().decrypt(data)
