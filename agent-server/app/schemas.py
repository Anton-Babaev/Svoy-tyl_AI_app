"""Pydantic-схемы (входные/выходные модели API)."""

from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field


class ORMModel(BaseModel):
    model_config = ConfigDict(from_attributes=True)


# ---------------------------------------------------------------
# Устройства / авторизация
# ---------------------------------------------------------------
class DeviceRegister(BaseModel):
    name: str = Field(min_length=1, max_length=120)
    registration_code: str


class DeviceOut(ORMModel):
    id: int
    name: str
    enabled: bool
    created_at: datetime
    last_seen_at: datetime | None


class TokenOut(BaseModel):
    device: DeviceOut
    token: str  # показывается один раз, храним только хэш


# ---------------------------------------------------------------
# Календарь / напоминания
# ---------------------------------------------------------------
class CalendarEventCreate(BaseModel):
    kind: str = Field(default="reminder", pattern="^(reminder|event|task|birthday)$")
    title: str = Field(min_length=1, max_length=255)
    description: str | None = None
    start_at: datetime
    end_at: datetime | None = None
    all_day: bool = False
    location: str | None = None
    importance: str = Field(default="high", pattern="^(high|medium|low)$")
    remind_minutes_before: int | None = Field(default=None, ge=0)
    recurring: str = Field(default="none", pattern="^(none|yearly)$")


class CalendarEventUpdate(BaseModel):
    kind: str | None = Field(default=None, pattern="^(reminder|event|task|birthday)$")
    title: str | None = Field(default=None, min_length=1, max_length=255)
    description: str | None = None
    start_at: datetime | None = None
    end_at: datetime | None = None
    all_day: bool | None = None
    location: str | None = None
    importance: str | None = Field(default=None, pattern="^(high|medium|low)$")
    remind_minutes_before: int | None = Field(default=None, ge=0)
    recurring: str | None = Field(default=None, pattern="^(none|yearly)$")


class CalendarEventOut(ORMModel):
    id: int
    kind: str
    title: str
    description: str | None
    start_at: datetime
    end_at: datetime | None
    all_day: bool
    location: str | None
    importance: str
    remind_minutes_before: int | None
    recurring: str
    notified: bool
    created_at: datetime
    updated_at: datetime


class CalendarDueAck(BaseModel):
    event_ids: list[int] = Field(min_length=1)


# ---------------------------------------------------------------
# Бэкап контактов
# ---------------------------------------------------------------
class ContactBackupIn(BaseModel):
    contacts: list[dict]
    source: str = "android"


class ContactBackupOut(ORMModel):
    id: int
    filename: str
    contact_count: int
    sha256: str
    size_bytes: int
    created_at: datetime


# ---------------------------------------------------------------
# Новости
# ---------------------------------------------------------------
class NewsCreate(BaseModel):
    source_kind: str = Field(default="user", pattern="^(user|world)$")
    title: str = Field(min_length=1, max_length=255)
    short_text: str | None = None
    body: str = Field(min_length=1)
    link: str | None = None
    vk_video_url: str | None = None
    rutube_iframe: str | None = None
    targets: list[str] = Field(default_factory=lambda: ["site"])
    source_url: str | None = None
    image_url: str | None = None


class NewsUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=255)
    short_text: str | None = None
    body: str | None = None
    link: str | None = None
    vk_video_url: str | None = None
    rutube_iframe: str | None = None
    targets: list[str] | None = None
    source_url: str | None = None
    image_url: str | None = None


class NewsOut(ORMModel):
    id: int
    source_kind: str
    title: str
    short_text: str | None
    body: str
    link: str | None
    vk_video_url: str | None
    rutube_iframe: str | None
    status: str
    targets: list
    source_url: str | None
    image_url: str | None
    published_targets: dict
    created_at: datetime
    published_at: datetime | None


class NewsImageOut(ORMModel):
    id: int
    file_path: str
    is_cover: bool
    order: int


class ContentDraftOut(ORMModel):
    id: int
    content_type: str
    title: str
    payload: dict
    status: str
    created_at: datetime
    published_at: datetime | None


class ContentDraftCreate(BaseModel):
    content_type: str = Field(pattern="^(event|project|measure|team)$")
    title: str = Field(min_length=1, max_length=255)
    payload: dict = Field(default_factory=dict)


class ContentDraftUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=255)
    payload: dict | None = None


# ---------------------------------------------------------------
# Учётные записи соцсетей
# ---------------------------------------------------------------
class SocialAccountCreate(BaseModel):
    platform: str = Field(pattern="^(vk|telegram|rutube|dzen|ok)$")
    name: str = Field(min_length=1, max_length=120)
    credential: dict  # JSON с токеном (шифруется при сохранении)


class SocialAccountOut(ORMModel):
    id: int
    platform: str
    name: str
    enabled: bool
    created_at: datetime


# ---------------------------------------------------------------
# Команда агента
# ---------------------------------------------------------------
class AgentCommandIn(BaseModel):
    transcript: str = Field(min_length=1)


class AgentCommandOut(ORMModel):
    id: int
    transcript: str
    intent: str | None
    payload: dict | None
    status: str
    result: dict | None
    created_at: datetime


class PersonCreate(BaseModel):
    name: str = Field(min_length=1, max_length=255)
    phone: str | None = Field(default=None, max_length=50)
    position: str | None = Field(default=None, max_length=255)
    interests: str | None = None
    agreements: str | None = None


class PersonUpdate(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=255)
    phone: str | None = Field(default=None, max_length=50)
    position: str | None = Field(default=None, max_length=255)
    interests: str | None = None
    agreements: str | None = None


class PersonOut(ORMModel):
    id: int
    name: str
    phone: str | None
    photo_path: str | None
    position: str | None
    interests: str | None
    agreements: str | None
    created_at: datetime
    updated_at: datetime
