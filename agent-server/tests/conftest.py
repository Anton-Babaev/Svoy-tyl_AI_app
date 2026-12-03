"""Фикстуры pytest для agent-server.

Все переменные окружения задаются ДО импорта приложения, чтобы
`get_settings()` (lru_cache) и module-level `engine` из `app.database`
инициализировались уже с тестовыми значениями (изолированная sqlite-БД,
сгенерированный Fernet-ключ, код регистрации и т.д.).
"""

import os
import tempfile
from pathlib import Path

from cryptography.fernet import Fernet

# ---------------------------------------------------------------------------
# Тестовое окружение (задаём строго до импорта app.*)
# ---------------------------------------------------------------------------
_TMPDIR = Path(tempfile.mkdtemp(prefix="agent_tests_"))
_DB_PATH = _TMPDIR / "test.db"

REGISTRATION_CODE = "test-code-123"

os.environ["REGISTRATION_CODE"] = REGISTRATION_CODE
os.environ["FERNET_KEY"] = Fernet.generate_key().decode()
os.environ["DATABASE_URL"] = f"sqlite:///{_DB_PATH.as_posix()}"
os.environ["CONTACTS_BACKUP_DIR"] = str(_TMPDIR / "backups" / "contacts")
# Ключ нужен, чтобы эндпоинт /agent/command не отвечал 503 при проверках;
# реальных сетевых вызовов в тестах нет (используется mock-клиент).
os.environ["DEEPSEEK_API_KEY"] = "test-deepseek-key"
# Явно задаём CORS_ORIGINS, чтобы значение из .env (напр. `CORS_ORIGINS=*`)
# не ломало парсинг list[str] в pydantic-settings.
os.environ["CORS_ORIGINS"] = '["*"]'
# Высокие лимиты, чтобы rate-limit не мешал остальным тестам (сам лимит
# проверяется отдельно через monkeypatch конкретного лимитера).
os.environ["REGISTER_RATE_LIMIT"] = "100000"
os.environ["COMMAND_RATE_LIMIT"] = "100000"
# Публикация на сайт (коннектор «site») — тестовые значения
os.environ["SITE_API_URL"] = "https://site.example"
os.environ["SITE_API_KEY"] = "test-site-key"

# ---------------------------------------------------------------------------
# Импорт приложения (после установки env)
# ---------------------------------------------------------------------------
import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

from app.database import Base, SessionLocal, engine  # noqa: E402
from app.main import app  # noqa: E402


@pytest.fixture(scope="function")
def db_session():
    """Изолированная БД на каждый тест: дропаем и заново создаём таблицы."""
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    yield
    Base.metadata.drop_all(bind=engine)


@pytest.fixture(scope="function")
def client(db_session):
    """TestClient как контекстный менеджер — чтобы сработал lifespan (create_all)."""
    with TestClient(app) as c:
        yield c


@pytest.fixture(scope="function")
def session(db_session):
    """Прямая SQLAlchemy-сессия для подготовки данных / проверок в БД."""
    s = SessionLocal()
    try:
        yield s
    finally:
        s.close()


@pytest.fixture(scope="function")
def auth_headers(client):
    """Регистрирует устройство и возвращает заголовки Authorization."""
    r = client.post(
        "/auth/register",
        json={"name": "test-device", "registration_code": REGISTRATION_CODE},
    )
    assert r.status_code == 201, r.text
    token = r.json()["token"]
    return {"Authorization": f"Bearer {token}"}
