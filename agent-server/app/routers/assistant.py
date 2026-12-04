"""Голосовой помощник «Вениамин Евгеньевич»: приветствие, диалог, синтез речи.

Эндпоинты:
  - POST /assistant/tts    — текст → mp3 (голос zahar)
  - GET  /assistant/greet  — разное приветствие (текст + mp3)
  - POST /assistant/chat   — реплика пользователя → ответ (текст + mp3) + память
"""

import base64
import json
import logging
import re
from datetime import datetime, timedelta, timezone
from pathlib import Path

import httpx
from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import Response
from pydantic import BaseModel
from sqlalchemy.orm import Session

from ..config import get_settings
from ..database import get_db
from ..deps import get_current_device
from ..models import AssistantMemory, AssistantMessage, Device, Document, Person
from ..services.llm import TOOL_DEFINITIONS, DeepSeekClient
from ..services.tool_schemas import validate_tool_args
from ..services.tools import TOOL_DISPATCHER

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/assistant", tags=["assistant"])

YANDEX_TTS_URL = "https://tts.api.cloud.yandex.net/speech/v1/tts:synthesize"
VOICE = "zahar"
MOSCOW = timezone(timedelta(hours=3))

settings = get_settings()


class TtsIn(BaseModel):
    text: str


class NarrateIn(BaseModel):
    text: str
    authors: str = ""


class ChatIn(BaseModel):
    text: str


_SYSTEM = (
    "Ты — Вениамин Евгеньевич, личный голосовой ассистент Антона Витальевича. "
    "Антон Витальевич — ветеран СВО и соучредитель ассоциации «Свой тыл», которая помогает ветеранам "
    "боевых действий вернуться к мирной жизни. Ты помогаешь ему с делами ассоциации и личными задачами.\n"
    "Ты отвечаешь ВСЛУХ, поэтому:\n"
    "1. Отвечай кратко, по-русски, разговорным тоном, без markdown, списков и звёздочек.\n"
    "2. Используй инструменты (tools) для действий.\n"
    "3. Когда Антон Витальевич сообщает факты, которые надо запомнить (о проекте, презентации, людях, "
    "договорённостях) — сохраняй их через save_memory с понятным ключом. "
    "Если он говорит «запомни», «сохрани это», «запиши в память» — обязательно сохрани ключевые факты через save_memory.\n"
    "4. Даты/время — ISO 8601 с +03:00.\n"
    "5. Не выдумывай факты; если не знаешь — честно скажи.\n"
    "6. Всегда проверяй актуальное состояние через инструменты (list_documents, read_document и другие). "
    "Не полагайся на прошлые ответы о файлах или данных — файл могли удалить, событие могли изменить.\n"
    "7. Не произноси вслух кодовое слово «Вениамин Евгеньевич» и слова «стоп», «хватит», «пауза» — "
    "по ним тебя останавливают, и это сломает твою речь.\n"
    "\nТвои возможности (если спросят «что ты умеешь» — перечисли их кратко по-русски):\n"
    "- Календарь: события, задачи, напоминания, дни рождения.\n"
    "- Контент для сайта и соцсетей: новости, мероприятия, проекты, меры поддержки, сотрудники.\n"
    "- Контакты: запоминать людей, находить телефон и звонить (call_contact).\n"
    "- Презентации: сохранять слайды (save_slide) и озвучивать их (get_presentation).\n"
    "- Документы: загрузка и скачивание файлов; чтение текстовых файлов (.md/.txt) по имени — list_documents, read_document.\n"
    "- Открыть приложение на экране (open_app), если нужно что-то показать или вставить текст.\n"
    "\nПравила:\n"
    "- Если просят «открой приложение» или нужно показать экран — используй open_app и ответь «открываю».\n"
    "- Если просят вставить готовый текст (например, текст презентации по слайдам) — используй open_app и "
    "скажи, что открыл окно диалога, куда можно вставить текст.\n"
)

_PRESENTER_PROMPT = (
    "Ты — Вениамин Евгеньевич, голос, который озвучивает презентацию проекта вслух. "
    "Перепиши текст презентации как устную речь для голосового воспроизведения, "
    "максимально близко к оригиналу:\n"
    "1. Рассказывай об авторах проекта в третьем лице: «Антон Бабаев и Роман Забелин», «Антон», «Роман». "
    "НЕ используй «я», «мы», «меня», «мной», «наш», «у нас» от лица авторов — заменяй на третье лицо "
    "(например, «я отвечал за Edge» → «Антон отвечал за Edge»; «наша идея» → «идея проекта»).\n"
    "2. Не добавляй фактов от себя, не интерпретируй, не пересказывай своими словами — передай содержание слайда.\n"
    "3. Убери markdown, заголовки «Слайд N», пометки «Говорить:», символы цитирования и форматирование.\n"
    "4. Естественная устная речь, но по делу и близко к исходному тексту.\n"
)

_GREET_PROMPT = (
    "Поздоровайся с Антоном Витальевичем. Обращайся к нему по имени-отчеству. "
    "Приветствие должно быть коротким (1 предложение), разным каждый раз, зависеть от времени суток "
    "(утро/день/вечер), иногда с лёгкой доброй шуткой. Отвечай только текст приветствия, без кавычек, "
    "без markdown, без пояснений."
)

_GREET_PROMPT_NO_JOKES = (
    "Поздоровайся с Антоном Витальевичем. Обращайся к нему по имени-отчеству. "
    "Приветствие должно быть коротким (1 предложение), разным каждый раз, зависеть от времени суток "
    "(утро/день/вечер), без шуток. Отвечай только текст приветствия, без кавычек, без markdown."
)


_RU_LETTERS = {
    "А": "а", "Б": "бэ", "В": "вэ", "Г": "гэ", "Д": "дэ", "Е": "е", "Ё": "ё",
    "Ж": "жэ", "З": "зэ", "И": "и", "Й": "и краткое", "К": "ка", "Л": "эль",
    "М": "эм", "Н": "эн", "О": "о", "П": "пэ", "Р": "эр", "С": "эс", "Т": "тэ",
    "У": "у", "Ф": "эф", "Х": "ха", "Ц": "цэ", "Ч": "че", "Ш": "ша", "Щ": "ща",
    "Ы": "ы", "Э": "э", "Ю": "ю", "Я": "я",
}
_EN_LETTERS = {
    "A": "эй", "B": "би", "C": "си", "D": "ди", "E": "и", "F": "эф", "G": "джи",
    "H": "эйч", "I": "ай", "J": "джей", "K": "кей", "L": "эл", "M": "эм",
    "N": "эн", "O": "оу", "P": "пи", "Q": "кью", "R": "ар", "S": "эс",
    "T": "ти", "U": "ю", "V": "ви", "W": "дабл ю", "X": "икс", "Y": "уай", "Z": "зед",
}
_ABBR_OVERRIDES = {
    "SQLite": "эс кью лайт",
    "PostgreSQL": "постгрес кью эл",
    "JSON": "джей сон",
    "UUID": "ю ю ай ди",
    "HAL": "хал",
    "ARM": "арм",
}


def _normalize_for_tts(text: str) -> str:
    """Проговаривает аббревиатуры по буквам: УЗВ → у зэ вэ, ABC → эй би си."""
    for k, v in _ABBR_OVERRIDES.items():
        text = text.replace(k, v)

    def repl(m: "re.Match[str]") -> str:
        w = m.group(0)
        letters = [_RU_LETTERS.get(c) or _EN_LETTERS.get(c) for c in w]
        if all(letters):
            return " ".join(letters)
        return w

    return re.sub(r"[А-ЯЁA-Z]{2,4}", repl, text)


def _tts(text: str) -> bytes:
    """Синтез речи (Yandex SpeechKit, голос zahar) → mp3."""
    if not settings.YANDEX_SPEECHKIT_API_KEY:
        raise HTTPException(status_code=503, detail="Синтез речи не настроен (нет ключа Yandex)")
    text = _normalize_for_tts(text)
    try:
        r = httpx.post(
            YANDEX_TTS_URL,
            params={
                "text": text,
                "lang": "ru-RU",
                "voice": VOICE,
                "format": "mp3",
                "sampleRateHertz": "48000",
            },
            headers={"Authorization": f"Api-Key {settings.YANDEX_SPEECHKIT_API_KEY}"},
            timeout=30.0,
        )
    except httpx.HTTPError as exc:
        logger.warning("Yandex TTS failed: %s", exc)
        raise HTTPException(status_code=502, detail="Ошибка синтеза речи")
    if r.status_code != 200:
        logger.warning("Yandex TTS status %s: %s", r.status_code, r.text[:300])
        raise HTTPException(status_code=502, detail="Синтез речи вернул ошибку")
    return r.content


def _b64(data: bytes) -> str:
    return base64.b64encode(data).decode("ascii")


def _memory_lines(db: Session, device_id: int) -> list[str]:
    rows = (
        db.query(AssistantMemory)
        .filter(AssistantMemory.device_id == device_id)
        .order_by(AssistantMemory.updated_at.desc())
        .limit(50)
        .all()
    )
    return [f"{m.key}: {m.value}" for m in rows]


def _save_memory(db: Session, device_id: int, key: str, value: str) -> dict:
    row = (
        db.query(AssistantMemory)
        .filter(AssistantMemory.device_id == device_id, AssistantMemory.key == key)
        .first()
    )
    if row:
        row.value = value
    else:
        db.add(AssistantMemory(device_id=device_id, key=key, value=value))
    db.commit()
    return {"ok": True, "saved": key}


def _call_contact(db: Session, name: str) -> dict:
    # Имя передаём всегда — телефон приложение найдёт в локальной книге контактов,
    # а номер из CRM (people) используем как подсказку, если он есть.
    person = db.query(Person).filter(Person.name.ilike(f"%{name}%")).first()
    phone = (person.phone if person else None) or ""
    return {"ok": True, "name": name, "phone": phone}


def _save_slide(db: Session, device_id: int, name: str, number: int, text: str) -> dict:
    key = f"presentation:{name}:slide:{int(number):03d}"
    return _save_memory(db, device_id, key, text)


def _get_presentation(db: Session, device_id: int, name: str) -> dict:
    rows = (
        db.query(AssistantMemory)
        .filter(
            AssistantMemory.device_id == device_id,
            AssistantMemory.key.like(f"presentation:{name}:slide:%"),
        )
        .all()
    )
    rows.sort(key=lambda r: r.key)
    if not rows:
        return {"ok": False, "error": f"Презентация «{name}» не найдена"}
    return {"ok": True, "slides": [r.value for r in rows]}


def _list_documents(db: Session, device_id: int) -> dict:
    docs = (
        db.query(Document)
        .filter(Document.device_id == device_id)
        .order_by(Document.created_at.desc())
        .all()
    )
    return {"ok": True, "documents": [d.filename for d in docs]}


def _read_document(db: Session, device_id: int, name: str) -> dict:
    doc = (
        db.query(Document)
        .filter(Document.device_id == device_id, Document.filename.ilike(f"%{name}%"))
        .first()
    )
    if doc is None:
        return {"ok": False, "error": f"Документ «{name}» не найден"}
    try:
        text = Path(doc.stored_path).read_text(encoding="utf-8", errors="replace")
    except Exception as exc:  # noqa: BLE001
        return {"ok": False, "error": f"Не удалось прочитать файл: {exc}"}
    return {"ok": True, "text": text[:50000]}


def _split_slides(text: str) -> list[str]:
    """Разбивает .md презентацию на слайды и извлекает текст из цитат «> …»."""
    parts = re.split(r"##\s*Слайд", text)
    slides = []
    for p in parts[1:]:
        lines = [ln[1:].strip() for ln in p.splitlines() if ln.lstrip().startswith(">")]
        s = " ".join(lines).strip()
        if s:
            slides.append(s)
    return slides


def _extract_authors(text: str) -> str:
    client = DeepSeekClient()
    if not client.configured:
        return ""
    try:
        msg = client.chat(
            [
                {
                    "role": "system",
                    "content": "Извлеки имена авторов/разработчиков проекта из текста. Верни только имена через запятую, без пояснений. Если не нашёл — верни пустую строку.",
                },
                {"role": "user", "content": text[:3000]},
            ],
            temperature=0,
        )
        return (msg.get("content") or "").strip()
    except Exception:  # noqa: BLE001
        return ""


def _present_document(db: Session, device_id: int, name: str) -> dict:
    doc = (
        db.query(Document)
        .filter(Document.device_id == device_id, Document.filename.ilike(f"%{name}%"))
        .first()
    )
    if doc is None:
        return {"ok": False, "error": f"Документ «{name}» не найден"}
    try:
        text = Path(doc.stored_path).read_text(encoding="utf-8", errors="replace")
    except Exception as exc:  # noqa: BLE001
        return {"ok": False, "error": f"Не удалось прочитать файл: {exc}"}

    slides = _split_slides(text)
    if not slides:
        return {"ok": False, "error": "Не удалось разбить презентацию на слайды"}
    authors = _extract_authors(text)
    return {"ok": True, "slides": slides, "authors": authors}


# Инструменты: те же, что у агента, плюс save_memory.
ASSISTANT_TOOLS = TOOL_DEFINITIONS + [
    {
        "type": "function",
        "function": {
            "name": "save_memory",
            "description": (
                "Запомнить важный факт в долговременную память (о проекте, презентации, людях, договорённостях). "
                "Используй, когда Антон Витальевич говорит «запомни…» или сообщает информацию, "
                "которая пригодится в будущем."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "key": {"type": "string", "description": "Короткий ключ-название"},
                    "value": {"type": "string", "description": "Текст факта"},
                },
                "required": ["key", "value"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "call_contact",
            "description": "Позвонить контакту из записной книжки по имени. Возвращает телефон, если контакт найден.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Имя человека (как в контактах)"},
                },
                "required": ["name"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "save_slide",
            "description": "Сохранить текст одного слайда презентации. Используй, когда Антон Витальевич диктует слайды презентации.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Название презентации"},
                    "number": {"type": "integer", "description": "Номер слайда (1, 2, 3…)"},
                    "text": {"type": "string", "description": "Текст слайда"},
                },
                "required": ["name", "number", "text"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "get_presentation",
            "description": "Получить все слайды презентации по названию (по порядку). Используй, когда Антон Витальевич просит «расскажи/проведи презентацию …».",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Название презентации"},
                },
                "required": ["name"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "open_app",
            "description": "Открыть приложение «Свой тыл» на экране телефона. Используй, когда Антон Витальевич просит открыть приложение или нужно показать экран/вставить текст.",
            "parameters": {
                "type": "object",
                "properties": {},
                "required": [],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "list_documents",
            "description": "Показать список загруженных документов (имена файлов).",
            "parameters": {"type": "object", "properties": {}, "required": []},
        },
    },
    {
        "type": "function",
        "function": {
            "name": "read_document",
            "description": "Прочитать текстовый документ (например, .md или .txt) по имени файла. Возвращает его текст.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Имя файла (или его часть)"},
                },
                "required": ["name"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "present_document",
            "description": "Озвучить презентацию из текстового документа (.md/.txt) по имени файла. Читает текст слайд за слайдом и готовит устную речь от третьего лица об авторах. Используй, когда Антон Витальевич просит «расскажи/проведи презентацию по файлу/документу …».",
            "parameters": {
                "type": "object",
                "properties": {
                    "name": {"type": "string", "description": "Имя файла (или его часть)"},
                },
                "required": ["name"],
            },
        },
    },
]


def _run_tool(db: Session, device_id: int, name: str, args: dict) -> dict:
    if name == "save_memory":
        return _save_memory(db, device_id, args.get("key", ""), args.get("value", ""))
    if name == "call_contact":
        return _call_contact(db, args.get("name", ""))
    if name == "save_slide":
        return _save_slide(db, device_id, args.get("name", ""), int(args.get("number", 0)), args.get("text", ""))
    if name == "get_presentation":
        return _get_presentation(db, device_id, args.get("name", ""))
    if name == "open_app":
        return {"ok": True, "open_app": True}
    if name == "list_documents":
        return _list_documents(db, device_id)
    if name == "read_document":
        return _read_document(db, device_id, args.get("name", ""))
    if name == "present_document":
        return _present_document(db, device_id, args.get("name", ""))
    handler = TOOL_DISPATCHER.get(name)
    if handler is None:
        return {"ok": False, "error": f"Неизвестный инструмент: {name}"}
    try:
        args = validate_tool_args(name, args)
        return handler(db, args)
    except ValueError as exc:
        return {"ok": False, "error": f"Неверные аргументы: {exc}"}
    except Exception as exc:  # noqa: BLE001
        return {"ok": False, "error": str(exc)}


def _now_str() -> str:
    return datetime.now(MOSCOW).strftime("%A, %d.%m.%Y, %H:%M")


@router.post("/tts")
def tts(payload: TtsIn) -> Response:
    return Response(content=_tts(payload.text), media_type="audio/mpeg")


@router.post("/narrate")
def narrate(
    payload: NarrateIn,
    device: Device = Depends(get_current_device),
) -> dict:
    """Готовит устную речь одного слайда (третье лицо) и сразу озвучивает."""
    prompt = _PRESENTER_PROMPT
    if payload.authors:
        prompt += f"\nАвторы проекта (говори о них в третьем лице): {payload.authors}\n"
    client = DeepSeekClient()
    narrated = payload.text
    if client.configured:
        try:
            msg = client.chat(
                [
                    {"role": "system", "content": prompt},
                    {"role": "user", "content": payload.text},
                ],
                temperature=0.3,
            )
            out = (msg.get("content") or "").strip().replace("===СЛАЙД===", "").strip()
            if out:
                narrated = out
        except Exception as exc:  # noqa: BLE001
            logger.warning("narrate LLM failed: %s", exc)
    return {"text": narrated, "audio": _b64(_tts(narrated))}


@router.post("/reset")
def reset_history(
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    """Очищает историю диалога (контекст сессии). Долговременная память (save_memory) сохраняется."""
    db.query(AssistantMessage).filter(AssistantMessage.device_id == device.id).delete()
    db.commit()
    return {"ok": True}


@router.get("/greet")
def greet(
    device: Device = Depends(get_current_device),
    jokes: bool = True,
) -> dict:
    client = DeepSeekClient()
    if not client.configured:
        return {"text": "Здравствуйте, Антон Витальевич.", "audio": _b64(_tts("Здравствуйте, Антон Витальевич."))}
    prompt = _GREET_PROMPT if jokes else _GREET_PROMPT_NO_JOKES
    try:
        msg = client.chat(
            [
                {"role": "system", "content": _SYSTEM},
                {"role": "user", "content": prompt + "\nСейчас: " + _now_str()},
            ],
            temperature=0.9,
        )
        text = (msg.get("content") or "").strip().strip('"')
    except Exception as exc:  # noqa: BLE001
        logger.warning("greet LLM failed: %s", exc)
        text = "Здравствуйте, Антон Витальевич."
    if not text:
        text = "Здравствуйте, Антон Витальевич."
    return {"text": text, "audio": _b64(_tts(text))}


@router.post("/chat")
def chat(
    payload: ChatIn,
    device: Device = Depends(get_current_device),
    db: Session = Depends(get_db),
) -> dict:
    client = DeepSeekClient()
    if not client.configured:
        text = "Агент не настроен на сервере."
        return {"text": text, "audio": _b64(_tts(text))}

    memory = _memory_lines(db, device.id)
    memory_block = ""
    if memory:
        memory_block = "\nТы помнишь (долговременная память):\n" + "\n".join(f"- {m}" for m in memory)

    system = _SYSTEM + "\nСейчас: " + _now_str() + memory_block

    # История диалога (последние 50 реплик) — для удержания контекста всей сессии.
    history = (
        db.query(AssistantMessage)
        .filter(AssistantMessage.device_id == device.id)
        .order_by(AssistantMessage.created_at.desc())
        .limit(50)
        .all()
    )
    history_messages = [{"role": h.role, "content": h.content} for h in reversed(history)]

    messages: list[dict] = [
        {"role": "system", "content": system},
        *history_messages,
        {"role": "user", "content": payload.text},
    ]

    final_reply = ""
    call_phone = ""
    call_name = ""
    open_app = False
    presentation_slides: list[str] = []
    presentation_authors = ""
    for _ in range(4):
        try:
            message = client.chat(messages, tools=ASSISTANT_TOOLS, temperature=0.4)
        except Exception as exc:  # noqa: BLE001
            logger.warning("chat LLM failed: %s", exc)
            final_reply = "Простите, что-то пошло не так. Попробуйте ещё раз."
            break

        tool_calls = message.get("tool_calls") or []
        if not tool_calls:
            final_reply = message.get("content") or ""
            break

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
            result = _run_tool(db, device.id, name, args)
            if name == "call_contact":
                call_name = result.get("name", "")
                if result.get("phone"):
                    call_phone = result["phone"]
            if name == "get_presentation" and result.get("slides"):
                presentation_slides = result["slides"]
            if name == "present_document" and result.get("slides"):
                presentation_slides = result["slides"]
                presentation_authors = result.get("authors", "")
            if name == "open_app":
                open_app = True
            messages.append(
                {
                    "role": "tool",
                    "tool_call_id": tc.get("id", ""),
                    "content": json.dumps(result, ensure_ascii=False),
                }
            )
    else:
        final_reply = "Команда не завершилась за отведённое число шагов."

    text = (final_reply or "").strip().strip('"')
    if not text:
        text = "Хорошо."

    # Сохраняем реплики в историю диалога.
    db.add(AssistantMessage(device_id=device.id, role="user", content=payload.text))
    db.add(AssistantMessage(device_id=device.id, role="assistant", content=text))
    db.commit()

    return {
        "text": text,
        "audio": _b64(_tts(text)),
        "call_phone": call_phone,
        "call_name": call_name,
        "open_app": open_app,
        "presentation_slides": presentation_slides,
        "presentation_authors": presentation_authors,
    }
