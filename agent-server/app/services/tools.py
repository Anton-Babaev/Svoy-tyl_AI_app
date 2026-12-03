"""Исполнители LLM-инструментов и диспетчер.

Инструменты относятся к двум доменам:
- планировщик (личный календарь): create_reminder / create_event / create_task /
  create_birthday / list_calendar;
- контент (публикация на сайт/соцсети): draft_news / create_site_event /
  create_project / create_support_measure / add_team_member.

Описания инструментов для LLM — в services/llm.py (TOOL_DEFINITIONS);
валидация аргументов — в services/tool_schemas.py; оркестрация — в services/agent.py.
"""

from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

from sqlalchemy.orm import Session

from ..models import CalendarEvent, ContentDraft, NewsPost, Person
from .news import create_news_post

MOSCOW = ZoneInfo("Europe/Moscow")


def parse_dt(value: str) -> datetime:
    """Разбирает дату/время из строки LLM. Наивные даты считаем московскими."""
    dt = datetime.fromisoformat(value.strip())
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=MOSCOW)
    return dt


# ---------------------------------------------------------------------------
# Планировщик (личный календарь)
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
        importance=args.get("importance", "high"),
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


# ---------------------------------------------------------------------------
# Контент (публикация на сайт/соцсети)
# ---------------------------------------------------------------------------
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


def tool_backup_contacts(db: Session, args: dict) -> dict:
    # Фактическая передача контактов идёт отдельным запросом с телефона.
    # Здесь лишь даём понятный ответ агенту/пользователю.
    return {"ok": True, "message": "Бэкап контактов запускается с телефона при следующей синхронизации."}


def tool_save_person_info(db: Session, args: dict) -> dict:
    """Запомнить информацию о человеке (контакт): должность/увлечения/договорённости."""
    name = args["name"].strip()
    person = db.query(Person).filter(Person.name.ilike(name)).first()
    if person is None:
        person = Person(name=name)
        db.add(person)
        db.flush()
    if args.get("position"):
        person.position = args["position"].strip()
    if args.get("interests"):
        new = args["interests"].strip()
        person.interests = new if not person.interests else (person.interests + ", " + new)
    if args.get("agreements"):
        new = args["agreements"].strip()
        person.agreements = new if not person.agreements else (person.agreements + "; " + new)
    db.commit()
    return {"ok": True, "person_id": person.id, "name": person.name}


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
    "save_person_info": tool_save_person_info,
}
