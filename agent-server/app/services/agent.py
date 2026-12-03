"""Оркестратор агента: текст команды → DeepSeek (tool-use) → выполнение.

Полный цикл:
  1. Логируем команду (AgentCommand).
  2. Отправляем распознанный текст в DeepSeek с описанием инструментов.
  3. Если модель вызывает инструмент — выполняем его через диспетчер и
     возвращаем результат модели для финального ответа (до 3 итераций).
  4. Возвращаем ответ пользователю + структурированную сводку действий.
"""

import json
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

from sqlalchemy.orm import Session

from ..models import AgentCommand, CalendarEvent, ContentDraft, NewsPost
from .llm import TOOL_DEFINITIONS, DeepSeekClient
from .news import create_news_post
from .tool_schemas import validate_tool_args

MOSCOW = ZoneInfo("Europe/Moscow")

SYSTEM_PROMPT = (
    "Ты — личный голосовой ассистент Антона. Антон — ветеран СВО и соучредитель "
    "ассоциации «Свой тыл», помогает ветеранам боевых действий интегрироваться в "
    "гражданскую экономику. Твоя задача — закрывать его рутинные дела.\n"
    "Правила:\n"
    "1. Используй предоставленные инструменты (tools), чтобы выполнить действие.\n"
    "2. Даты и время передавай в ISO 8601 с московским часовым поясом (+03:00), "
    "например 2026-12-05T14:00:00+03:00.\n"
    "3. После выполнения кратко подтверди по-русски, что сделано.\n"
    "4. Не выдумывай результаты — действуй строго через инструменты.\n"
    "5. Если запрос не относится к твоим функциям, вежливо скажи, что не можешь этого сделать."
)


def _system_prompt() -> str:
    """Системный промпт с актуальной датой/временем (для разрешения относительных дат)."""
    now = datetime.now(MOSCOW)
    return (
        SYSTEM_PROMPT
        + "\n\nСейчас: "
        + now.strftime("%A, %d.%m.%Y, %H:%M")
        + " (Москва). При вычислении относительных дат («завтра», «в пятницу», "
        "«сегодня вечером») отталкивайся строго от этой даты."
    )


def parse_dt(value: str) -> datetime:
    """Разбирает дату/время из строки LLM. Наивные даты считаем московскими."""
    dt = datetime.fromisoformat(value.strip())
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=MOSCOW)
    return dt


# ---------------------------------------------------------------------------
# Исполнители инструментов (диспетчер)
# ---------------------------------------------------------------------------
def tool_create_reminder(db: Session, args: dict) -> dict:
    event = CalendarEvent(
        kind="reminder",
        title=args["title"],
        start_at=parse_dt(args["when"]),
        description=args.get("note"),
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    return {"ok": True, "event_id": event.id, "title": event.title, "when": event.start_at.isoformat()}


def tool_create_event(db: Session, args: dict) -> dict:
    event = CalendarEvent(
        kind="event",
        title=args["title"],
        start_at=parse_dt(args["start"]),
        end_at=parse_dt(args["end"]) if args.get("end") else None,
        location=args.get("location"),
        description=args.get("description"),
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    return {"ok": True, "event_id": event.id, "title": event.title, "start": event.start_at.isoformat()}


def tool_create_task(db: Session, args: dict) -> dict:
    due = args.get("due") or args.get("when")
    event = CalendarEvent(
        kind="task",
        title=args["title"],
        start_at=parse_dt(due) if due else datetime.now(MOSCOW),
        description=args.get("note"),
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    return {"ok": True, "event_id": event.id, "title": event.title, "due": event.start_at.isoformat()}


def tool_create_birthday(db: Session, args: dict) -> dict:
    dt = parse_dt(args["date"])
    now = datetime.now(MOSCOW)
    # Нормализуем к ближайшему наступлению (в этом или следующем году)
    target = dt.replace(year=now.year)
    if target.date() < now.date():
        target = target.replace(year=now.year + 1)
    event = CalendarEvent(
        kind="birthday",
        title=args["name"],
        start_at=target,
        recurring="yearly",
        description=args.get("note"),
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    return {"ok": True, "event_id": event.id, "name": event.title, "date": event.start_at.isoformat()}


def tool_draft_news(db: Session, args: dict) -> dict:
    post = create_news_post(
        db,
        source_kind="user",
        title=args["title"],
        body=args["body"],
        short_text=args.get("short_text"),
        link=args.get("link"),
        targets=args.get("targets") or ["site"],
        status="pending_approval",
    )
    return {"ok": True, "news_id": post.id, "title": post.title, "status": post.status}


def tool_create_site_event(db: Session, args: dict) -> dict:
    draft = ContentDraft(
        content_type="event",
        title=args["title"],
        payload={
            "title": args["title"],
            "description": args.get("description", ""),
            "short_description": args.get("short_description", ""),
            "start_date": args.get("start_date"),
            "end_date": args.get("end_date"),
            "location": args.get("location", ""),
            "address": args.get("address", ""),
        },
        status="pending_approval",
    )
    db.add(draft)
    db.commit()
    db.refresh(draft)
    return {"ok": True, "draft_id": draft.id, "title": draft.title, "type": "event"}


def tool_create_project(db: Session, args: dict) -> dict:
    draft = ContentDraft(
        content_type="project",
        title=args["title"],
        payload={
            "title": args["title"],
            "description": args.get("description", ""),
            "start_date": args.get("start_date"),
            "end_date": args.get("end_date"),
        },
        status="pending_approval",
    )
    db.add(draft)
    db.commit()
    db.refresh(draft)
    return {"ok": True, "draft_id": draft.id, "title": draft.title, "type": "project"}


def tool_create_support_measure(db: Session, args: dict) -> dict:
    draft = ContentDraft(
        content_type="measure",
        title=args["title"],
        payload={"title": args["title"], "description": args.get("description", "")},
        status="pending_approval",
    )
    db.add(draft)
    db.commit()
    db.refresh(draft)
    return {"ok": True, "draft_id": draft.id, "title": draft.title, "type": "measure"}


def tool_add_team_member(db: Session, args: dict) -> dict:
    draft = ContentDraft(
        content_type="team",
        title=args["full_name"],
        payload={
            "full_name": args["full_name"],
            "position": args["position"],
            "member_type": args.get("member_type", "employee"),
            "description": args.get("description", ""),
            "website": args.get("website", ""),
        },
        status="pending_approval",
    )
    db.add(draft)
    db.commit()
    db.refresh(draft)
    return {"ok": True, "draft_id": draft.id, "title": draft.title, "type": "team"}


def tool_list_calendar(db: Session, args: dict) -> dict:
    period = args.get("period", "week")
    now = datetime.now(MOSCOW)
    end = {
        "today": now.replace(hour=23, minute=59, second=59),
        "week": now + timedelta(days=7),
        "month": now + timedelta(days=30),
    }[period]
    events = (
        db.query(CalendarEvent)
        .filter(CalendarEvent.start_at >= now, CalendarEvent.start_at <= end)
        .order_by(CalendarEvent.start_at)
        .all()
    )
    items = [
        {"id": e.id, "title": e.title, "start": e.start_at.isoformat(), "kind": e.kind}
        for e in events
    ]
    return {"ok": True, "period": period, "count": len(items), "events": items}


def tool_backup_contacts(db: Session, args: dict) -> dict:
    # Фактическая передача контактов идёт отдельным запросом с телефона.
    # Здесь лишь даём понятный ответ агенту/пользователю.
    return {"ok": True, "message": "Бэкап контактов запускается с телефона при следующей синхронизации."}


TOOL_DISPATCHER = {
    "create_reminder": tool_create_reminder,
    "create_event": tool_create_event,
    "create_task": tool_create_task,
    "create_birthday": tool_create_birthday,
    "draft_news": tool_draft_news,
    "create_site_event": tool_create_site_event,
    "create_project": tool_create_project,
    "create_support_measure": tool_create_support_measure,
    "add_team_member": tool_add_team_member,
    "list_calendar": tool_list_calendar,
    "backup_contacts": tool_backup_contacts,
}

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
