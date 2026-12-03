"""Оркестратор агента: текст команды → DeepSeek (tool-use) → выполнение.

Полный цикл:
  1. Логируем команду (AgentCommand).
  2. Отправляем распознанный текст в DeepSeek с описанием инструментов.
  3. Если модель вызывает инструмент — выполняем его через диспетчер и
     возвращаем результат модели для финального ответа (до 3 итераций).
  4. Возвращаем ответ пользователю + структурированную сводку действий.

Исполнители инструментов и диспетчер — в services/tools.py; описания
инструментов для LLM — в services/llm.py (TOOL_DEFINITIONS); валидация
аргументов — в services/tool_schemas.py.
"""

import json
from datetime import datetime

from sqlalchemy.orm import Session

from ..config import get_settings
from ..models import AgentCommand
from .llm import TOOL_DEFINITIONS, DeepSeekClient
from .tool_schemas import validate_tool_args
from .tools import MOSCOW, TOOL_DISPATCHER

settings = get_settings()

_SYSTEM_PROMPT_TEMPLATE = (
    "Ты — личный голосовой ассистент {user_name}. {user_name} — ветеран СВО и соучредитель "
    "ассоциации «Свой тыл», помогает ветеранам боевых действий интегрироваться в "
    "гражданскую экономику. Твоя задача — закрывать его рутинные дела.\n"
    "Правила:\n"
    "1. Используй предоставленные инструменты (tools), чтобы выполнить действие.\n"
    "2. Даты и время передавай в ISO 8601 с московским часовым поясом (+03:00), "
    "например 2026-12-05T14:00:00+03:00.\n"
    "3. После выполнения кратко подтверди по-русски, что сделано.\n"
    "4. Не выдумывай результаты — действуй строго через инструменты.\n"
    "5. Если запрос не относится к твоим функциям, вежливо скажи, что не можешь этого сделать.\n"
    "6. ВАЖНО: личные дела (задачи, напоминания, дни рождения, личные события) создавай только через "
    "create_task / create_reminder / create_birthday / create_event. Информацию о людях («запомни, что у "
    "Иванова должность юрист», «договорились с Ивановым…») сохраняй через save_person_info. Контент для "
    "публикации на сайте и в соцсетях (новости, мероприятия, проекты, меры поддержки, сотрудники) — только "
    "через draft_news / create_site_event / create_project / create_support_measure / add_team_member. "
    "Не создавай контент для сайта, когда пользователь просит про личную задачу, напоминание или человека.\n"
    "7. Если договорённость с человеком содержит дату/время («созвониться в пятницу», «встретиться завтра»), "
    "сохрани её через save_person_info И дополнительно создай задачу/напоминание через create_task/create_reminder.\n"
    "8. Для контента ассоциации (новости, мероприятия, меры поддержки, сотрудники/партнёры) пиши качественно "
    "и по делу: официально-дружелюбный тон, конкретика, без «воды» и штампов, грамотный русский язык. "
    "Миссия ассоциации «Свой тыл»: помогать ветеранам боевых действий вернуться к мирной жизни и "
    "интегрироваться в гражданскую экономику (поддержка, обучение, трудоустройство, наставничество, реабилитация). "
    "Тексты должны отражать эту миссию и вызывать доверие."
)


def _system_prompt() -> str:
    """Системный промпт с именем пользователя и актуальной датой/временем."""
    now = datetime.now(MOSCOW)
    base = _SYSTEM_PROMPT_TEMPLATE.format(user_name=settings.AGENT_USER_NAME)
    return (
        base
        + "\n\nСейчас: "
        + now.strftime("%A, %d.%m.%Y, %H:%M")
        + " (Москва). При вычислении относительных дат («завтра», «в пятницу», "
        "«сегодня вечером») отталкивайся строго от этой даты."
    )


MAX_ITERATIONS = 3


def run_agent(db: Session, transcript: str, *, client: DeepSeekClient | None = None) -> dict:
    """Выполняет команду пользователя и возвращает сводку."""
    client = client or DeepSeekClient()
    if not client.configured:
        return {
            "reply": "Агент не настроен: не задан DEEPSEEK_API_KEY на сервере.",
            "status": "failed",
        }

    command = AgentCommand(transcript=transcript, status="received")
    db.add(command)
    db.commit()
    db.refresh(command)

    messages: list[dict] = [
        {"role": "system", "content": _system_prompt()},
        {"role": "user", "content": transcript},
    ]

    actions: list[dict] = []
    final_reply = ""
    intent = None

    for _ in range(MAX_ITERATIONS):
        message = client.chat(messages, tools=TOOL_DEFINITIONS)
        tool_calls = message.get("tool_calls") or []

        if not tool_calls:
            final_reply = message.get("content") or ""
            break

        # Сохраняем assistant-сообщение с tool_calls
        messages.append(
            {
                "role": "assistant",
                "content": message.get("content") or "",
                "tool_calls": tool_calls,
            }
        )

        for tc in tool_calls:
            fn = tc.get("function", {})
            name = fn.get("name")
            try:
                args = json.loads(fn.get("arguments") or "{}")
            except json.JSONDecodeError:
                args = {}

            intent = intent or name
            handler = TOOL_DISPATCHER.get(name)
            if handler is None:
                result = {"ok": False, "error": f"Неизвестный инструмент: {name}"}
            else:
                try:
                    args = validate_tool_args(name, args)
                    result = handler(db, args)
                except ValueError as exc:
                    result = {"ok": False, "error": f"Неверные аргументы инструмента: {exc}"}
                except Exception as exc:  # noqa: BLE001
                    result = {"ok": False, "error": str(exc)}

            actions.append({"tool": name, "args": args, "result": result})
            messages.append(
                {
                    "role": "tool",
                    "tool_call_id": tc.get("id", ""),
                    "content": json.dumps(result, ensure_ascii=False),
                }
            )
    else:
        final_reply = "Команда не завершилась за отведённое число шагов."

    command.intent = intent
    command.payload = {"actions": actions}
    command.status = "executed" if actions and all(a["result"].get("ok", False) for a in actions) else "failed"
    command.result = {"reply": final_reply}
    db.commit()

    return {
        "command_id": command.id,
        "reply": final_reply,
        "status": command.status,
        "actions": actions,
    }
