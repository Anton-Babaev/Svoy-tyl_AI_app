"""Тесты оркестратора агента через mock-клиент DeepSeek.

Проверяем, что инструменты create_reminder и draft_news реально создают
CalendarEvent и NewsPost (со статусом pending_approval) в БД.
"""

from app.models import CalendarEvent, NewsPost
from app.services import agent as agent_service


class FakeClient:
    """Mock DeepSeek-клиента: первый вызов — tool_call, второй — финальный ответ."""

    configured = True

    def __init__(self, tool_name: str, arguments: str):
        self._tool_name = tool_name
        self._arguments = arguments
        self.calls = 0

    def chat(self, messages, tools=None, temperature=0.2):
        self.calls += 1
        if self.calls == 1:
            return {
                "content": None,
                "tool_calls": [
                    {
                        "id": "call_1",
                        "type": "function",
                        "function": {
                            "name": self._tool_name,
                            "arguments": self._arguments,
                        },
                    }
                ],
            }
        return {"content": "Готово."}


def test_create_reminder(session):
    client = FakeClient(
        "create_reminder",
        '{"title": "Позвонить в МТПП", "when": "2026-12-05T14:00:00+03:00", "note": "уточнить"}',
    )
    result = agent_service.run_agent(
        session, "Напомни позвонить в МТПП завтра в два", client=client
    )

    assert result["status"] == "executed", result
    assert result["reply"] == "Готово."

    events = session.query(CalendarEvent).all()
    assert len(events) == 1
    assert events[0].kind == "reminder"
    assert events[0].title == "Позвонить в МТПП"
    assert events[0].description == "уточнить"


def test_draft_news(session):
    client = FakeClient(
        "draft_news",
        '{"title": "Открытие центра", "body": "Сегодня открыли центр помощи.", "targets": ["site", "vk"]}',
    )
    result = agent_service.run_agent(
        session, "Подготовь новость про открытие центра", client=client
    )

    assert result["status"] == "executed", result

    posts = session.query(NewsPost).all()
    assert len(posts) == 1
    assert posts[0].title == "Открытие центра"
    assert posts[0].status == "pending_approval"
    assert posts[0].targets == ["site", "vk"]


def test_tool_args_reject_oversize_title(session):
    """Prompt injection не может создать запись с заголовком длиннее лимита."""
    client = FakeClient(
        "create_reminder",
        '{"title": "' + "A" * 300 + '", "when": "2026-12-05T14:00:00+03:00"}',
    )
    result = agent_service.run_agent(session, "Напомни", client=client)
    assert result["status"] == "failed", result
    assert session.query(CalendarEvent).count() == 0


def test_tool_args_reject_invalid_date(session):
    """Невалидная дата отклоняется до создания записи."""
    client = FakeClient(
        "create_reminder",
        '{"title": "Позвонить", "when": "завтра"}',
    )
    result = agent_service.run_agent(session, "Напомни", client=client)
    assert result["status"] == "failed", result
    assert session.query(CalendarEvent).count() == 0


def test_tool_args_reject_unknown_target(session):
    """Запрещённая цель публикации отклоняется."""
    client = FakeClient(
        "draft_news",
        '{"title": "x", "body": "y", "targets": ["evil"]}',
    )
    result = agent_service.run_agent(session, "Новость", client=client)
    assert result["status"] == "failed", result
    assert session.query(NewsPost).count() == 0
