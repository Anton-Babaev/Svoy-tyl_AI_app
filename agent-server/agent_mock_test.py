"""Тест оркестратора с mock-клиентом DeepSeek (без реального API-ключа)."""

import os

from cryptography.fernet import Fernet

os.environ["FERNET_KEY"] = Fernet.generate_key().decode()
os.environ["DATABASE_URL"] = "sqlite:///./_agent_test.db"
if os.path.exists("_agent_test.db"):
    os.remove("_agent_test.db")

from app.database import Base, SessionLocal, engine  # noqa: E402
from app.models import CalendarEvent  # noqa: E402
from app.services import agent as agent_service  # noqa: E402

Base.metadata.create_all(bind=engine)


class FakeClient:
    configured = True

    def __init__(self):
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
                            "name": "create_reminder",
                            "arguments": '{"title": "Позвонить в МТПП", "when": "2026-12-05T14:00:00+03:00"}',
                        },
                    }
                ],
            }
        return {"content": "Напоминание создано."}


db = SessionLocal()
result = agent_service.run_agent(db, "Напомни позвонить в МТПП завтра в два", client=FakeClient())

assert result["status"] == "executed", result
ev = db.query(CalendarEvent).first()
assert ev is not None and ev.title == "Позвонить в МТПП", ev
assert ev.kind == "reminder"

print("AGENT MOCK OK:", result["reply"])
