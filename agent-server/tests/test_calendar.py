"""Тесты календаря: создание, список, upcoming, due, правка, удаление."""

from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

import pytest

MOSCOW = ZoneInfo("Europe/Moscow")


def _now():
    return datetime.now(MOSCOW)


def test_create_event(client, auth_headers):
    start = (_now() + timedelta(hours=1)).isoformat()
    r = client.post(
        "/calendar",
        json={"kind": "reminder", "title": "Позвонить", "start_at": start},
        headers=auth_headers,
    )
    assert r.status_code == 201, r.text
    ev = r.json()
    assert ev["title"] == "Позвонить"
    assert ev["kind"] == "reminder"
    assert ev["id"] > 0


def test_list_events(client, auth_headers):
    base = _now() + timedelta(days=1)
    r1 = client.post(
        "/calendar",
        json={"title": "Первое", "start_at": base.isoformat()},
        headers=auth_headers,
    )
    r2 = client.post(
        "/calendar",
        json={"title": "Второе", "start_at": (base + timedelta(hours=2)).isoformat()},
        headers=auth_headers,
    )
    assert r1.status_code == 201 and r2.status_code == 201

    lst = client.get("/calendar", headers=auth_headers)
    assert lst.status_code == 200
    titles = [e["title"] for e in lst.json()]
    assert titles == ["Первое", "Второе"]  # сортировка по start_at


def test_list_events_range(client, auth_headers):
    base = datetime(2026, 6, 1, 10, 0, 0, tzinfo=MOSCOW)
    inside = client.post(
        "/calendar",
        json={"title": "Внутри", "start_at": base.isoformat()},
        headers=auth_headers,
    ).json()
    client.post(
        "/calendar",
        json={"title": "Позже", "start_at": (base + timedelta(days=10)).isoformat()},
        headers=auth_headers,
    )
    client.post(
        "/calendar",
        json={"title": "Раньше", "start_at": (base - timedelta(days=10)).isoformat()},
        headers=auth_headers,
    )

    start = (base - timedelta(days=1)).isoformat()
    end = (base + timedelta(days=1)).isoformat()
    r = client.get(
        "/calendar",
        params={"start": start, "end": end},
        headers=auth_headers,
    )
    assert r.status_code == 200
    assert [e["id"] for e in r.json()] == [inside["id"]]


def test_upcoming(client, auth_headers):
    # Событие в ближайшие 2 часа — попадёт в period=week
    future = (_now() + timedelta(hours=2)).isoformat()
    past = (_now() - timedelta(hours=2)).isoformat()
    client.post("/calendar", json={"title": "Скоро", "start_at": future}, headers=auth_headers)
    client.post("/calendar", json={"title": "Было", "start_at": past}, headers=auth_headers)

    r = client.get("/calendar/upcoming?period=week", headers=auth_headers)
    assert r.status_code == 200
    titles = [e["title"] for e in r.json()]
    assert "Скоро" in titles
    assert "Было" not in titles


def test_due_reminders_readonly_and_ack(client, auth_headers):
    past = (_now() - timedelta(minutes=10)).isoformat()
    r = client.post(
        "/calendar",
        json={
            "kind": "reminder",
            "title": "Просрочено",
            "start_at": past,
            "remind_minutes_before": 0,
        },
        headers=auth_headers,
    )
    assert r.status_code == 201
    ev_id = r.json()["id"]

    # GET /due — только чтение: возвращает событие, но НЕ помечает уведомлённым
    due = client.get("/calendar/due", headers=auth_headers)
    assert due.status_code == 200
    assert [e["id"] for e in due.json()] == [ev_id]
    due_again = client.get("/calendar/due", headers=auth_headers)
    assert [e["id"] for e in due_again.json()] == [ev_id]

    # Явный ack помечает уведомлённым; повторный ack идемпотентен
    ack = client.post("/calendar/due/ack", json={"event_ids": [ev_id]}, headers=auth_headers)
    assert [e["id"] for e in ack.json()] == [ev_id]
    ack_again = client.post("/calendar/due/ack", json={"event_ids": [ev_id]}, headers=auth_headers)
    assert ack_again.json() == []
    assert client.get("/calendar/due", headers=auth_headers).json() == []


def test_update_event(client, auth_headers):
    start = (_now() + timedelta(hours=3)).isoformat()
    ev = client.post(
        "/calendar",
        json={"title": "Старое", "start_at": start},
        headers=auth_headers,
    ).json()

    r = client.patch(
        f"/calendar/{ev['id']}",
        json={"title": "Новое", "location": "Офис"},
        headers=auth_headers,
    )
    assert r.status_code == 200, r.text
    assert r.json()["title"] == "Новое"
    assert r.json()["location"] == "Офис"
    assert r.json()["kind"] == "reminder"  # не изменялось


def test_delete_event(client, auth_headers):
    start = (_now() + timedelta(hours=4)).isoformat()
    ev = client.post(
        "/calendar",
        json={"title": "Удалить", "start_at": start},
        headers=auth_headers,
    ).json()

    r = client.delete(f"/calendar/{ev['id']}", headers=auth_headers)
    assert r.status_code == 204

    gone = client.get(f"/calendar/{ev['id']}", headers=auth_headers)
    assert gone.status_code == 404


def test_calendar_requires_auth(client):
    assert client.get("/calendar").status_code == 401
