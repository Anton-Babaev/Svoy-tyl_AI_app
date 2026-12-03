"""Поиск по задачам, новостям и контенту (личный помощник)."""

from fastapi import APIRouter, Depends, Query
from sqlalchemy import or_
from sqlalchemy.orm import Session

from ..database import get_db
from ..deps import get_current_device
from ..models import CalendarEvent, ContentDraft, Device, NewsPost, Person

router = APIRouter(prefix="/search", tags=["search"])

_TYPE_LABELS = {
    "event": "Мероприятие",
    "project": "Проект",
    "measure": "Мера поддержки",
    "team": "Человек",
}


@router.get("")
def search(
    q: str = Query(default="", max_length=200),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[dict]:
    """Ищет подстроку по задачам/дням рождения, новостям и контенту."""
    q = q.strip()
    if len(q) < 2:
        return []

    like = f"%{q}%"
    results: list[dict] = []

    # Задачи и дни рождения (календарь)
    for ev in (
        db.query(CalendarEvent)
        .filter(
            or_(
                CalendarEvent.title.ilike(like),
                CalendarEvent.description.ilike(like),
                CalendarEvent.location.ilike(like),
            ),
            CalendarEvent.kind.in_(["task", "birthday"]),
        )
        .order_by(CalendarEvent.start_at.desc())
        .limit(20)
        .all()
    ):
        results.append({
            "type": "calendar",
            "id": ev.id,
            "title": ev.title,
            "subtitle": ev.start_at.strftime("%d.%m.%Y %H:%M"),
            "kind": ev.kind,
        })

    # Новости
    for n in (
        db.query(NewsPost)
        .filter(
            or_(
                NewsPost.title.ilike(like),
                NewsPost.short_text.ilike(like),
                NewsPost.body.ilike(like),
            )
        )
        .order_by(NewsPost.created_at.desc())
        .limit(20)
        .all()
    ):
        results.append({
            "type": "news",
            "id": n.id,
            "title": n.title,
            "subtitle": "Новость · " + n.status,
            "kind": "news",
        })

    # Контент (мероприятия/проекты/меры/люди)
    for c in (
        db.query(ContentDraft)
        .filter(ContentDraft.title.ilike(like))
        .order_by(ContentDraft.created_at.desc())
        .limit(20)
        .all()
    ):
        results.append({
            "type": "content",
            "id": c.id,
            "title": c.title,
            "subtitle": _TYPE_LABELS.get(c.content_type, c.content_type) + " · " + c.status,
            "kind": c.content_type,
        })

    # Контакты (люди)
    for p in (
        db.query(Person)
        .filter(
            or_(
                Person.name.ilike(like),
                Person.position.ilike(like),
                Person.interests.ilike(like),
                Person.agreements.ilike(like),
            )
        )
        .order_by(Person.name)
        .limit(20)
        .all()
    ):
        results.append({
            "type": "person",
            "id": p.id,
            "title": p.name,
            "subtitle": p.position or "Контакт",
            "kind": "person",
        })

    return results
