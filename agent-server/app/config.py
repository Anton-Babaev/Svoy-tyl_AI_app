"""Конфигурация приложения (читается из переменных окружения / .env)."""

from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    # Приложение
    APP_NAME: str = "Tyl Assistant"
    ENV: str = "development"  # development | production
    DEBUG: bool = False

    # База данных (sqlite для разработки, postgresql+psycopg2 для продакшена)
    DATABASE_URL: str = "sqlite:///./agent.db"

    # Безопасность
    SECRET_KEY: str = "change-me"
    FERNET_KEY: str = ""  # base64-ключ Fernet (32 байта)
    REGISTRATION_CODE: str = ""  # код для первичной регистрации устройства

    # Rate limiting (in-memory, на процесс)
    REGISTER_RATE_LIMIT: int = 10  # попыток регистрации в минуту на IP
    COMMAND_RATE_LIMIT: int = 30  # команд агента в минуту на устройство

    # DeepSeek
    DEEPSEEK_API_KEY: str = ""
    DEEPSEEK_BASE_URL: str = "https://api.deepseek.com"
    DEEPSEEK_MODEL: str = "deepseek-chat"

    # Yandex SpeechKit (распознавание речи с пунктуацией)
    YANDEX_SPEECHKIT_API_KEY: str = ""
    YANDEX_SPEECHKIT_FOLDER_ID: str = ""

    # Персонализация системного промпта (не хардкодим PII в коде)
    AGENT_USER_NAME: str = "Антон"

    # CORS
    CORS_ORIGINS: list[str] = ["*"]

    # Хранение бэкапов контактов
    CONTACTS_BACKUP_DIR: str = "./backups/contacts"

    # Хранение изображений новостей (галерея)
    NEWS_IMAGES_DIR: str = "./uploads/news"
    CONTACTS_PHOTOS_DIR: str = "./uploads/contacts"
    # Модель Vosk для офлайн wake-word (скачивается приложением)
    MODELS_DIR: str = "./uploads/models"
    # Документы голосового помощника (загрузка/выгрузка файлов)
    DOCUMENTS_DIR: str = "./uploads/documents"

    # Автообновление приложения
    PUBLIC_BASE_URL: str = "https://agent.svoy-til.ru"
    LATEST_APP_VERSION_CODE: int = 80
    LATEST_APP_VERSION_NAME: str = "0.12.66"
    APK_DIR: str = "./uploads/apk"

    # Публикация новостей на сайт «Свой тыл» (Фаза 3)
    SITE_API_URL: str = ""  # например https://svoy-til.ru
    SITE_API_KEY: str = ""  # совпадает с SITE_API_KEY на сайте

    # Источники новостей для дайджеста (RSS/Atom). Настройте под свою тематику.
    NEWS_SOURCES: list[str] = [
        "https://tass.ru/rss/v2.xml",
        "https://ria.ru/export/rss2/index.xml",
    ]
    NEWS_DIGEST_MAX_ITEMS: int = 5  # сколько новых статей брать за один прогон

    @property
    def is_production(self) -> bool:
        return self.ENV == "production"


@lru_cache
def get_settings() -> Settings:
    return Settings()
