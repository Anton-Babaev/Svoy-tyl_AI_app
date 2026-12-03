"""Pydantic-схемы аргументов LLM-инструментов (защита от prompt injection).

Каждый инструмент получает строго валидированные аргументы: лишние поля
отбрасываются, длины и типы ограничены, даты должны быть ISO 8601, перечисления
проверяются. Невалидные аргументы отклоняются до выполнения инструмента —
модель не может создать «мусорную» запись (спам-заголовок, кривую дату,
запрещённую цель публикации).
"""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field, field_validator

TITLE_MAX = 255
TEXT_MAX = 20_000

# Telegram временно исключён (заблокирован в РФ, учётка не настроена)
TARGETS = ["site", "vk", "rutube", "dzen", "ok"]


class _Base(BaseModel):
    model_config = {"extra": "ignore"}


def _iso(value: str | None) -> str | None:
    """Проверяет, что строка — валидная ISO-дата/время (иначе ValueError)."""
    if value is None:
        return None
    datetime.fromisoformat(value)
    return value


class CreateReminderArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    when: str = Field(min_length=1, max_length=40)
    note: str | None = Field(default=None, max_length=TEXT_MAX)

    @field_validator("when")
    @classmethod
    def _when_iso(cls, v: str) -> str:
        return _iso(v)  # type: ignore[return-value]


class CreateEventArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    start: str = Field(min_length=1, max_length=40)
    end: str | None = Field(default=None, max_length=40)
    location: str | None = Field(default=None, max_length=500)
    description: str | None = Field(default=None, max_length=TEXT_MAX)

    @field_validator("start", "end")
    @classmethod
    def _iso(cls, v: str | None) -> str | None:
        return _iso(v)


class CreateTaskArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    due: str | None = Field(default=None, max_length=40)
    note: str | None = Field(default=None, max_length=TEXT_MAX)
    importance: Literal["high", "medium", "low"] = "high"

    @field_validator("due")
    @classmethod
    def _iso(cls, v: str | None) -> str | None:
        return _iso(v)


class SavePersonInfoArgs(_Base):
    name: str = Field(min_length=1, max_length=TITLE_MAX)
    position: str | None = Field(default=None, max_length=TITLE_MAX)
    interests: str | None = Field(default=None, max_length=TEXT_MAX)
    agreements: str | None = Field(default=None, max_length=TEXT_MAX)


class CreateBirthdayArgs(_Base):
    name: str = Field(min_length=1, max_length=TITLE_MAX)
    date: str = Field(min_length=1, max_length=40)
    note: str | None = Field(default=None, max_length=TEXT_MAX)

    @field_validator("date")
    @classmethod
    def _iso(cls, v: str) -> str:
        return _iso(v)  # type: ignore[return-value]


class DraftNewsArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    body: str = Field(min_length=1, max_length=TEXT_MAX)
    short_text: str | None = Field(default=None, max_length=TEXT_MAX)
    link: str | None = Field(default=None, max_length=1000)
    targets: list[str] = Field(default_factory=lambda: ["site"], max_length=6)

    @field_validator("targets")
    @classmethod
    def _targets(cls, v: list[str]) -> list[str]:
        if any(t not in TARGETS for t in v):
            raise ValueError(f"Недопустимая цель публикации: {v}")
        return v


class CreateSiteEventArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    description: str = Field(min_length=1, max_length=TEXT_MAX)
    short_description: str | None = Field(default=None, max_length=500)
    start_date: str = Field(min_length=1, max_length=40)
    end_date: str | None = Field(default=None, max_length=40)
    location: str = Field(min_length=1, max_length=255)
    address: str | None = Field(default=None, max_length=500)

    @field_validator("start_date", "end_date")
    @classmethod
    def _iso(cls, v: str | None) -> str | None:
        return _iso(v)


class CreateProjectArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    description: str = Field(min_length=1, max_length=TEXT_MAX)
    start_date: str = Field(min_length=1, max_length=40)
    end_date: str | None = Field(default=None, max_length=40)

    @field_validator("start_date", "end_date")
    @classmethod
    def _iso(cls, v: str | None) -> str | None:
        return _iso(v)


class CreateSupportMeasureArgs(_Base):
    title: str = Field(min_length=1, max_length=TITLE_MAX)
    description: str = Field(min_length=1, max_length=TEXT_MAX)


class AddTeamMemberArgs(_Base):
    full_name: str = Field(min_length=1, max_length=255)
    position: str = Field(min_length=1, max_length=255)
    member_type: Literal["employee", "partner"] = "employee"
    description: str | None = Field(default=None, max_length=TEXT_MAX)
    website: str | None = Field(default=None, max_length=500)


class ListCalendarArgs(_Base):
    period: Literal["today", "week", "month"] = "week"


TOOL_ARGS_SCHEMAS: dict[str, type[BaseModel]] = {
    "create_reminder": CreateReminderArgs,
    "create_event": CreateEventArgs,
    "create_task": CreateTaskArgs,
    "save_person_info": SavePersonInfoArgs,
    "create_birthday": CreateBirthdayArgs,
    "draft_news": DraftNewsArgs,
    "create_site_event": CreateSiteEventArgs,
    "create_project": CreateProjectArgs,
    "create_support_measure": CreateSupportMeasureArgs,
    "add_team_member": AddTeamMemberArgs,
    "list_calendar": ListCalendarArgs,
    # backup_contacts — без аргументов
}


def validate_tool_args(name: str, args: dict) -> dict:
    """Валидирует аргументы инструмента; возвращает очищенный dict или бросает ValueError."""
    schema = TOOL_ARGS_SCHEMAS.get(name)
    if schema is None:
        return args  # инструмент без схемы (backup_contacts) либо неизвестный
    return schema(**args).model_dump()
