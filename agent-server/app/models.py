"""ORM-модели (SQLAlchemy 2.0)."""

import datetime

from sqlalchemy import JSON, Boolean, DateTime, ForeignKey, Integer, String, Text
from sqlalchemy.orm import Mapped, mapped_column

from .database import Base


def utcnow() -> datetime.datetime:
    return datetime.datetime.now(datetime.timezone.utc)


class Device(Base):
    """Зарегистрированное устройство (телефон). Храним только хэш токена."""

    __tablename__ = "devices"

    id: Mapped[int] = mapped_column(primary_key=True)
    name: Mapped[str] = mapped_column(String(120))
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    enabled: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    last_seen_at: Mapped[datetime.datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)


class CalendarEvent(Base):
    """Личное событие или напоминание в календаре."""

    __tablename__ = "calendar_events"

    id: Mapped[int] = mapped_column(primary_key=True)
    kind: Mapped[str] = mapped_column(String(20), default="reminder")  # reminder | event | task | birthday
    title: Mapped[str] = mapped_column(String(255))
    description: Mapped[str | None] = mapped_column(Text, nullable=True)
    start_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), index=True)
    end_at: Mapped[datetime.datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    all_day: Mapped[bool] = mapped_column(Boolean, default=False)
    location: Mapped[str | None] = mapped_column(String(500), nullable=True)
    importance: Mapped[str] = mapped_column(String(20), default="high", server_default="high")  # high | medium | low
    remind_minutes_before: Mapped[int | None] = mapped_column(Integer, nullable=True)
    recurring: Mapped[str] = mapped_column(String(20), default="none", server_default="none")  # none | yearly (дни рождения)
    notified: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime.datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )


class ContactBackup(Base):
    """Метаданные о зашифрованном бэкапе контактов (сами данные — файл на диске)."""

    __tablename__ = "contact_backups"

    id: Mapped[int] = mapped_column(primary_key=True)
    filename: Mapped[str] = mapped_column(String(255))
    contact_count: Mapped[int] = mapped_column(Integer, default=0)
    sha256: Mapped[str] = mapped_column(String(64))
    size_bytes: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)


class NewsPost(Base):
    """Новость, подготовленная агентом для публикации (сайт + соцсети)."""

    __tablename__ = "news_posts"

    id: Mapped[int] = mapped_column(primary_key=True)
    source_kind: Mapped[str] = mapped_column(String(20), default="user")  # user | world
    title: Mapped[str] = mapped_column(String(255))
    short_text: Mapped[str | None] = mapped_column(Text, nullable=True)  # короткий текст для превью
    body: Mapped[str] = mapped_column(Text)
    link: Mapped[str | None] = mapped_column(String(1000), nullable=True)  # ссылка (опционально)
    vk_video_url: Mapped[str | None] = mapped_column(String(1000), nullable=True)  # ссылка на VK-видео
    rutube_iframe: Mapped[str | None] = mapped_column(Text, nullable=True)  # Rutube iframe
    status: Mapped[str] = mapped_column(String(20), default="draft", index=True)
    # draft | pending_approval | approved | published | partial | failed | rejected
    targets: Mapped[list] = mapped_column(JSON, default=list)  # ["site","vk","telegram",...]
    source_url: Mapped[str | None] = mapped_column(String(1000), nullable=True)
    image_url: Mapped[str | None] = mapped_column(String(1000), nullable=True)
    published_targets: Mapped[dict] = mapped_column(JSON, default=dict)  # {"vk": {"post_id": ...}}
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    published_at: Mapped[datetime.datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)


class NewsImage(Base):
    """Изображение новости (галерея). Одно помечается как обложка (is_cover)."""

    __tablename__ = "news_images"

    id: Mapped[int] = mapped_column(primary_key=True)
    news_id: Mapped[int] = mapped_column(ForeignKey("news_posts.id", ondelete="CASCADE"), index=True)
    file_path: Mapped[str] = mapped_column(String(500))
    is_cover: Mapped[bool] = mapped_column(Boolean, default=False)
    order: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ContentDraft(Base):
    """Черновик контента для публикации на сайте (по контракту).

    Хранит тип контента и его поля (payload) в ожидании согласования,
    затем публикуется через API сайта.
    """

    __tablename__ = "content_drafts"

    id: Mapped[int] = mapped_column(primary_key=True)
    content_type: Mapped[str] = mapped_column(String(20), index=True)  # event | project | measure | team
    title: Mapped[str] = mapped_column(String(255))  # для отображения в списке
    payload: Mapped[dict] = mapped_column(JSON, default=dict)  # поля по контракту
    status: Mapped[str] = mapped_column(String(20), default="pending_approval", index=True)
    # pending_approval | approved | published | rejected
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    published_at: Mapped[datetime.datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)


class ContentDraftImage(Base):
    """Изображение черновика контента (обложка + галерея)."""

    __tablename__ = "content_draft_images"

    id: Mapped[int] = mapped_column(primary_key=True)
    draft_id: Mapped[int] = mapped_column(ForeignKey("content_drafts.id", ondelete="CASCADE"), index=True)
    file_path: Mapped[str] = mapped_column(String(500))
    is_cover: Mapped[bool] = mapped_column(Boolean, default=False)
    order: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class SocialAccount(Base):
    """Учётная запись соцсети (токен хранится зашифрованным через Fernet)."""

    __tablename__ = "social_accounts"

    id: Mapped[int] = mapped_column(primary_key=True)
    platform: Mapped[str] = mapped_column(String(20), index=True)  # vk | telegram | rutube | dzen | ok
    name: Mapped[str] = mapped_column(String(120))
    credential_enc: Mapped[str] = mapped_column(Text)  # Fernet-шифрованный JSON с токеном
    enabled: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class AgentCommand(Base):
    """Журнал команд агента (для аудита и отладки)."""

    __tablename__ = "agent_commands"

    id: Mapped[int] = mapped_column(primary_key=True)
    transcript: Mapped[str] = mapped_column(Text)
    intent: Mapped[str | None] = mapped_column(String(50), nullable=True)
    payload: Mapped[dict | None] = mapped_column(JSON, nullable=True)
    status: Mapped[str] = mapped_column(String(20), default="received")
    # received | executed | failed | pending_approval
    result: Mapped[dict | None] = mapped_column(JSON, nullable=True)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)


class AssistantMemory(Base):
    """Долговременная память голосового помощника «Вениамин Евгеньевич»."""

    __tablename__ = "assistant_memory"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[int] = mapped_column(ForeignKey("devices.id", ondelete="CASCADE"), index=True)
    key: Mapped[str] = mapped_column(String(255))
    value: Mapped[str] = mapped_column(Text)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime.datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )


class AssistantMessage(Base):
    """История диалога голосового помощника (для удержания контекста)."""

    __tablename__ = "assistant_messages"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[int] = mapped_column(ForeignKey("devices.id", ondelete="CASCADE"), index=True)
    role: Mapped[str] = mapped_column(String(20))  # user | assistant
    content: Mapped[str] = mapped_column(Text)
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)


class Document(Base):
    """Файл (документ), загруженный через голосового помощника."""

    __tablename__ = "documents"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[int] = mapped_column(ForeignKey("devices.id", ondelete="CASCADE"), index=True)
    filename: Mapped[str] = mapped_column(String(255))
    mime_type: Mapped[str] = mapped_column(String(120), default="application/octet-stream")
    size_bytes: Mapped[int] = mapped_column(Integer, default=0)
    stored_path: Mapped[str] = mapped_column(String(500))
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class FeatureRequest(Base):
    """Запрос на доработку/исправление приложения (раздел «Фичи»)."""

    __tablename__ = "feature_requests"

    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[int] = mapped_column(ForeignKey("devices.id", ondelete="CASCADE"), index=True)
    category: Mapped[str] = mapped_column(String(20), default="feature")  # bug | feature | improvement
    title: Mapped[str] = mapped_column(String(255))
    description: Mapped[str] = mapped_column(Text, default="")
    priority: Mapped[str] = mapped_column(String(10), default="medium")  # high | medium | low
    status: Mapped[str] = mapped_column(String(20), default="new")  # new | done
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class Person(Base):
    """Сохранённый контакт (личная CRM): человек и заметки о нём."""

    __tablename__ = "people"

    id: Mapped[int] = mapped_column(primary_key=True)
    name: Mapped[str] = mapped_column(String(255))
    phone: Mapped[str | None] = mapped_column(String(50), nullable=True)
    photo_path: Mapped[str | None] = mapped_column(String(500), nullable=True)  # uploads/contacts/xxx.jpg
    position: Mapped[str | None] = mapped_column(String(255), nullable=True)  # должность/роль
    interests: Mapped[str | None] = mapped_column(Text, nullable=True)  # увлечения
    agreements: Mapped[str | None] = mapped_column(Text, nullable=True)  # договорённости
    created_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime.datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)
