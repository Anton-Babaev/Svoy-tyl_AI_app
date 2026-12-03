"""CLI для периодических задач (запускается по cron на сервере).

Примеры:
    python -m app.cli digest
    python -m app.cli due-reminders
"""

import sys

from .database import Base, SessionLocal, engine
from .services import digest as digest_service


def _cmd_digest() -> int:
    db = SessionLocal()
    try:
        result = digest_service.run_digest(db)
        print(result)
        return 0 if result.get("ok") else 1
    finally:
        db.close()


def _cmd_due_reminders() -> int:
    # Напоминания доставляет приложение через GET /calendar/due;
    # здесь для полноты просто выводим число непрочитанных событий.
    from datetime import datetime
    from zoneinfo import ZoneInfo

    from .models import CalendarEvent

    db = SessionLocal()
    try:
        now = datetime.now(ZoneInfo("Europe/Moscow"))
        n = (
            db.query(CalendarEvent)
            .filter(CalendarEvent.notified.is_(False), CalendarEvent.start_at <= now)
            .count()
        )
        print(f"Непрочитанных напоминаний: {n}")
        return 0
    finally:
        db.close()


COMMANDS = {
    "digest": _cmd_digest,
    "due-reminders": _cmd_due_reminders,
}


def main() -> int:
    Base.metadata.create_all(bind=engine)
    if len(sys.argv) < 2 or sys.argv[1] not in COMMANDS:
        print(f"Использование: python -m app.cli <{'|'.join(COMMANDS)}>")
        return 2
    return COMMANDS[sys.argv[1]]()


if __name__ == "__main__":
    raise SystemExit(main())
