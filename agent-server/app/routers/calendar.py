"""Личный календарь и напоминания."""

from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

import httpx
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import and_
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import CalendarEvent, Device, utcnow
from ..schemas import CalendarEventCreate, CalendarEventOut, CalendarEventUpdate

router = APIRouter(prefix="/calendar", tags=["calendar"])

settings = get_settings()

MOSCOW = ZoneInfo("Europe/Moscow")


def _now() -> datetime:
    return datetime.now(MOSCOW)


def _as_moscow(dt: datetime) -> datetime:
    """Приводит datetime к московской таймзоне.

    SQLite не хранит tzinfo, поэтому прочитанные из БД datetime — naive;
    считаем их московскими.
    """
    return dt if dt.tzinfo is not None else dt.replace(tzinfo=MOSCOW)


@router.get("", response_model=list[CalendarEventOut])
def list_events(
    start: datetime | None = Query(default=None),
    end: datetime | None = Query(default=None),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[CalendarEvent]:
    q = db.query(CalendarEvent)
    if start is not None and end is not None:
        # События, пересекающиеся с заданным интервалом
        q = q.filter(and_(CalendarEvent.start_at < end, CalendarEvent.start_at >= start))
    return q.order_by(CalendarEvent.start_at).all()


@router.get("/upcoming", response_model=list[CalendarEventOut])
def upcoming(
    period: str = Query(default="week", pattern="^(today|week|month)$"),
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[CalendarEvent]:
    now = _now()
    end = {
        "today": now.replace(hour=23, minute=59, second=59),
        "week": now + timedelta(days=7),
        "month": now + timedelta(days=30),
    }[period]
    return (
        db.query(CalendarEvent)
        .filter(CalendarEvent.start_at >= now, CalendarEvent.start_at <= end)
        .order_by(CalendarEvent.start_at)
        .all()
    )


@router.get("/due", response_model=list[CalendarEventOut])
def due_reminders(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[CalendarEvent]:
    """События, чьё время уведомления наступило и которые ещё не отмечены.

    Приложение периодически опрашивает этот эндпоинт и показывает локальные
    уведомления. При вызове события помечаются как уведомлённые.
    """
    now = _now()
    candidates = (
        db.query(CalendarEvent)
        .filter(CalendarEvent.notified.is_(False))
        .all()
    )
    due: list[CalendarEvent] = []
    for event in candidates:
        notify_at = _as_moscow(event.start_at) - timedelta(minutes=event.remind_minutes_before or 0)
        if notify_at <= now:
            due.append(event)
            if event.recurring == "yearly":
                # ежегодное событие (день рождения): сдвигаем на следующий год
                st = _as_moscow(event.start_at)
                event.start_at = st.replace(year=st.year + 1)
                event.notified = False
            else:
                event.notified = True
    db.commit()
    return due


@router.get("/site")
def site_events(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> list[dict]:
    """Публичные мероприятия с сайта (для отображения в календаре отдельным слоем)."""
    if not settings.SITE_API_URL:
        return []
    try:
        url = settings.SITE_API_URL.rstrip("/") + "/api/events/list/"
        with httpx.Client(timeout=15.0) as client:
            resp = client.get(url)
            resp.raise_for_status()
            data = resp.json()
        return data.get("events", [])
    except Exception:  # noqa: BLE001
        return []


@router.get("/{event_id}", response_model=CalendarEventOut)
def get_event(
    event_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> CalendarEvent:
    event = db.get(CalendarEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Событие не найдено")
    return event


@router.post("", response_model=CalendarEventOut, status_code=status.HTTP_201_CREATED)
def create_event(
    payload: CalendarEventCreate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> CalendarEvent:
    event = CalendarEvent(**payload.model_dump())
    db.add(event)
    db.commit()
    db.refresh(event)
    return event


@router.patch("/{event_id}", response_model=CalendarEventOut)
def update_event(
    event_id: int,
    payload: CalendarEventUpdate,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> CalendarEvent:
    event = db.get(CalendarEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Событие не найдено")
    for key, value in payload.model_dump(exclude_unset=True).items():
        setattr(event, key, value)
    event.updated_at = utcnow()
    db.commit()
    db.refresh(event)
    return event


@router.delete("/{event_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_event(
    event_id: int,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> None:
    event = db.get(CalendarEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Событие не найдено")
    db.delete(event)
    db.commit()
