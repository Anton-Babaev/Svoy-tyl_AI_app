"""Smoke-тест основных флоу (запускать из корня agent-server)."""

import os
import tempfile

# Ключи/код задаём ДО импорта приложения
from cryptography.fernet import Fernet

os.environ["REGISTRATION_CODE"] = "test-code-123"
os.environ["FERNET_KEY"] = Fernet.generate_key().decode()
os.environ["CONTACTS_BACKUP_DIR"] = tempfile.mkdtemp(prefix="contacts_")
os.environ["DATABASE_URL"] = "sqlite:///./_smoke.db"

if os.path.exists("_smoke.db"):
    os.remove("_smoke.db")

from fastapi.testclient import TestClient  # noqa: E402

from app.main import app  # noqa: E402

with TestClient(app) as c:
    # 1. Health
    assert c.get("/health").status_code == 200

    # 2. Регистрация устройства
    r = c.post("/auth/register", json={"name": "pixel", "registration_code": "test-code-123"})
    assert r.status_code == 201, r.text
    token = r.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}

    # Неверный код регистрации
    assert c.post("/auth/register", json={"name": "x", "registration_code": "wrong"}).status_code == 403

    # 3. Календарь
    r = c.post("/calendar", json={"kind": "reminder", "title": "Позвонить", "start_at": "2026-12-05T14:00:00+03:00"}, headers=headers)
    assert r.status_code == 201, r.text
    ev = r.json()
    assert ev["title"] == "Позвонить"

    assert c.get("/calendar/upcoming?period=week", headers=headers).status_code == 200
    assert c.get("/calendar", headers=headers).json()[0]["id"] == ev["id"]

    # 4. Новости
    r = c.post("/news", json={"title": "Новость", "body": "Текст", "targets": ["site"]}, headers=headers)
    assert r.status_code == 201, r.text
    nid = r.json()["id"]
    assert c.get("/news", headers=headers).json()[0]["id"] == nid

    # 5. Бэкап контактов
    r = c.post("/contacts/backup", json={"contacts": [{"name": "Антон", "phone": "+79990000000"}]}, headers=headers)
    assert r.status_code == 201, r.text
    bid = r.json()["id"]
    lst = c.get("/contacts/backup", headers=headers).json()
    assert len(lst) == 1
    dl = c.get(f"/contacts/backup/{bid}", headers=headers)
    assert dl.status_code == 200
    assert dl.json()["contacts"][0]["name"] == "Антон"

    # 6. Без токена — 401
    assert c.get("/calendar", headers={}).status_code == 401

    print("SMOKE OK")
