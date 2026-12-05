"""Клиент DeepSeek API (OpenAI-совместимый) + описание инструментов агента.

DeepSeek API: https://api.deepseek.com/chat/completions
Формат запроса/ответа совместим с OpenAI Chat Completions.
"""

from typing import Any

import httpx

from ..config import get_settings
from .http import with_retry

settings = get_settings()


class DeepSeekError(RuntimeError):
    """Ошибка обращения к DeepSeek API."""


# ---------------------------------------------------------------------------
# Описание инструментов, доступных агенту (MVP).
# Имена и схемы здесь должны совпадать с диспетчером в services/tools.py.
# ---------------------------------------------------------------------------
TOOL_DEFINITIONS: list[dict[str, Any]] = [
    {
        "type": "function",
        "function": {
            "name": "create_reminder",
            "description": "Создать напоминание на конкретное время. Используй, когда пользователь просит «напомни» / «напомни мне».",
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Текст напоминания"},
                    "when": {
                        "type": "string",
                        "description": "Дата и время напоминания в ISO 8601 (например 2026-12-05T14:00:00+03:00)",
                    },
                    "note": {"type": "string", "description": "Дополнительная заметка (необязательно)"},
                },
                "required": ["title", "when"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_event",
            "description": "Создать событие в личном календаре (с местом и длительностью).",
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string"},
                    "start": {"type": "string", "description": "Начало в ISO 8601"},
                    "end": {"type": "string", "description": "Окончание в ISO 8601 (необязательно)"},
                    "location": {"type": "string"},
                    "description": {"type": "string"},
                },
                "required": ["title", "start"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_task",
            "description": "Создать задачу (todo) в календаре, с опциональным сроком выполнения. Используй, когда пользователь просит «создать/добавить задачу» или называет дело, которое нужно сделать.",
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Текст задачи"},
                    "due": {"type": "string", "description": "Срок в ISO 8601 (необязательно)"},
                    "note": {"type": "string"},
                    "importance": {
                        "type": "string",
                        "enum": ["high", "medium", "low"],
                        "description": "Важность: high=очень важно, medium=важно, low=прочее. Если пользователь не уточнил — ставь high.",
                    },
                },
                "required": ["title"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_birthday",
            "description": "Создать день рождения (напоминание повторяется ежегодно).",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Имя человека"},
                    "date": {"type": "string", "description": "Дата рождения (день и месяц) в ISO 8601"},
                    "note": {"type": "string"},
                },
                "required": ["name", "date"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "save_person_info",
            "description": (
                "Запомнить информацию о человеке (контакт): должность, увлечения, договорённости. "
                "Если человека ещё нет — создаст. Если договорённость содержит дату/время, "
                "дополнительно создай задачу/напоминание через create_task/create_reminder."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Имя человека"},
                    "position": {"type": "string", "description": "Должность/роль"},
                    "interests": {"type": "string", "description": "Увлечения"},
                    "agreements": {"type": "string", "description": "Договорённости"},
                },
                "required": ["name"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "draft_news",
            "description": (
                "Подготовить НОВОСТЬ для публикации на сайте и в соцсетях (заголовок, превью, полный текст). "
                "Используй ТОЛЬКО когда пользователь явно хочет опубликовать новость/информацию для сайта или соцсетей. "
                "Для личных задач, напоминаний и дней рождения используй create_task / create_reminder / create_birthday."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Заголовок новости"},
                    "short_text": {"type": "string", "description": "Короткий текст для превью (карточки)"},
                    "body": {"type": "string", "description": "Полный текст новости"},
                    "link": {"type": "string", "description": "Ссылка (опционально)"},
                    "targets": {
                        "type": "array",
                        "items": {"type": "string", "enum": ["site", "vk", "rutube", "dzen", "ok"]},
                        "description": "Куда публиковать. По умолчанию ['site'].",
                    },
                },
                "required": ["title", "body"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "list_calendar",
            "description": "Показать события календаря за период (сегодня/неделя/месяц).",
            "parameters": {
                "type": "object",
                "properties": {
                    "period": {
                        "type": "string",
                        "enum": ["today", "week", "month"],
                        "description": "Период для просмотра",
                    }
                },
                "required": ["period"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "backup_contacts",
            "description": "Запустить бэкап контактов (данные придут с телефона отдельным запросом).",
            "parameters": {
                "type": "object",
                "properties": {},
                "required": [],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_site_event",
            "description": (
                "Создать публичное мероприятие ассоциации для сайта. Ты — организатор мероприятий: "
                "извлеки из контекста и оформи название, полное описание, краткое описание (для карточки), "
                "даты/время и место. Даты — в ISO 8601 с +03:00."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Название мероприятия"},
                    "description": {"type": "string", "description": "Полное описание"},
                    "short_description": {"type": "string", "description": "Краткое описание (для карточки)"},
                    "start_date": {"type": "string", "description": "Начало, ISO 8601"},
                    "end_date": {"type": "string", "description": "Окончание, ISO 8601"},
                    "location": {"type": "string", "description": "Место проведения"},
                    "address": {"type": "string", "description": "Адрес (необязательно)"},
                },
                "required": ["title", "description", "start_date", "end_date", "location"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_project",
            "description": (
                "Создать проект ассоциации для сайта. Ты — менеджер проектов: "
                "сформулируй название и описание проекта, определи даты. Даты — ISO 8601."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string"},
                    "description": {"type": "string"},
                    "start_date": {"type": "string", "description": "Дата начала, ISO 8601"},
                    "end_date": {"type": "string", "description": "Дата окончания (необязательно)"},
                },
                "required": ["title", "description", "start_date"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "create_support_measure",
            "description": (
                "Создать карточку меры поддержки для сайта. Ты — редактор справочника мер поддержки "
                "ветеранов: напиши название и описание меры."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "title": {"type": "string", "description": "Название меры"},
                    "description": {"type": "string", "description": "Описание меры"},
                },
                "required": ["title", "description"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "add_team_member",
            "description": (
                "Добавить человека в структуру ассоциации (сотрудник или партнёр) на сайт. Ты — кадровик: "
                "извлеки ФИО, должность, тип (employee/partner) и описание. Если тип не указан — employee."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "full_name": {"type": "string", "description": "ФИО"},
                    "position": {"type": "string", "description": "Должность"},
                    "member_type": {"type": "string", "enum": ["employee", "partner"], "description": "Тип"},
                    "description": {"type": "string", "description": "Краткое описание (необязательно)"},
                    "website": {"type": "string", "description": "Сайт (необязательно)"},
                },
                "required": ["full_name", "position"],
            },
        },
    },
]


class DeepSeekClient:
    """Минимальный клиент DeepSeek Chat Completions."""

    def __init__(self) -> None:
        self._api_key = settings.DEEPSEEK_API_KEY
        self._base_url = settings.DEEPSEEK_BASE_URL.rstrip("/")
        self._model = settings.DEEPSEEK_MODEL

    @property
    def configured(self) -> bool:
        return bool(self._api_key)

    def _headers(self) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {self._api_key}",
            "Content-Type": "application/json",
        }

    def _post(self, payload: dict[str, Any]) -> httpx.Response:
        """Отправляет POST к chat/completions (без ретрая — им управляет with_retry)."""
        with httpx.Client(timeout=60.0) as client:
            return client.post(
                f"{self._base_url}/chat/completions",
                headers=self._headers(),
                json=payload,
            )

    def chat(
        self,
        messages: list[dict[str, Any]],
        *,
        tools: list[dict[str, Any]] | None = None,
        temperature: float = 0.2,
    ) -> dict[str, Any]:
        """Один вызов chat/completions. Возвращает объект message (см. OpenAI)."""
        if not self.configured:
            raise DeepSeekError("DEEPSEEK_API_KEY не настроен.")

        payload: dict[str, Any] = {
            "model": self._model,
            "messages": messages,
            "temperature": temperature,
        }
        if tools:
            payload["tools"] = tools

        try:
            resp = with_retry(lambda: self._post(payload))
            resp.raise_for_status()
            data = resp.json()
        except httpx.HTTPStatusError as exc:
            detail = exc.response.text[:500]
            raise DeepSeekError(f"DeepSeek HTTP {exc.response.status_code}: {detail}") from exc
        except httpx.HTTPError as exc:
            raise DeepSeekError(f"Сетевая ошибка при обращении к DeepSeek: {exc}") from exc

        choices = data.get("choices") or []
        if not choices:
            raise DeepSeekError("DeepSeek вернул пустой ответ.")
        return choices[0].get("message", {})
