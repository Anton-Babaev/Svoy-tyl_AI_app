"""Дайджест новостей: забор RSS/Atom-лент и подготовка постов через DeepSeek.

Результат — новости со статусом pending_approval, которые Антон подтверждает
в приложении перед публикацией.
"""

import json
import xml.etree.ElementTree as ET
from datetime import datetime
from zoneinfo import ZoneInfo

import httpx
from sqlalchemy.orm import Session

from ..config import get_settings
from ..models import NewsPost
from .llm import DeepSeekClient
from .news import create_news_post

MOSCOW = ZoneInfo("Europe/Moscow")
settings = get_settings()

_NS = {"atom": "http://www.w3.org/2005/Atom"}


def fetch_feed(url: str) -> list[dict]:
    """Возвращает список статей [{title, link, summary}] из RSS 2.0 или Atom."""
    with httpx.Client(timeout=30.0, follow_redirects=True) as client:
        resp = client.get(url)
        resp.raise_for_status()
    root = ET.fromstring(resp.content)

    items: list[dict] = []
    # RSS 2.0
    for item in root.iter("item"):
        title = (item.findtext("title") or "").strip()
        link = (item.findtext("link") or "").strip()
        summary = (item.findtext("description") or "").strip()
        if title and link:
            items.append({"title": title, "link": link, "summary": summary})
    # Atom
    if not items:
        for entry in root.findall("atom:entry", _NS):
            title = (entry.findtext("atom:title", default="", namespaces=_NS) or "").strip()
            link_el = entry.find("atom:link", _NS)
            link = (link_el.get("href") or "").strip() if link_el is not None else ""
            summary = (entry.findtext("atom:summary", default="", namespaces=_NS) or "").strip()
            if title and link:
                items.append({"title": title, "link": link, "summary": summary})
    return items


def _strip_html(text: str) -> str:
    import re

    return re.sub(r"<[^>]+>", " ", text or "").strip()


def summarize_item(client: DeepSeekClient, item: dict) -> dict:
    """DeepSeek превращает статью в короткий пост под тематику ассоциации."""
    prompt = (
        "Сделай короткую новостную заметку (для ассоциации помощи ветеранам боевых "
        "действий и их интеграции в гражданскую экономику) из следующей статьи. "
        "Верни ТОЛЬКО JSON без пояснений в формате "
        '{"title": "...", "body": "..."}.\n\n'
        f"Заголовок статьи: {item['title']}\n"
        f"Текст: {_strip_html(item['summary'])[:3000]}"
    )
    message = client.chat(
        [
            {"role": "system", "content": "Ты редактор новостей. Отвечай строго JSON."},
            {"role": "user", "content": prompt},
        ],
        temperature=0.3,
    )
    content = (message.get("content") or "").strip()
    # Достаём JSON-объект из возможных обёрток вида ```json ... ```
    content = content.strip("`").removeprefix("json").strip()
    try:
        data = json.loads(content)
    except json.JSONDecodeError:
        data = {"title": item["title"], "body": _strip_html(item["summary"])[:1000]}
    return {"title": data.get("title", item["title"]), "body": data.get("body", "")}


def run_digest(db: Session, *, client: DeepSeekClient | None = None) -> dict:
    """Один прогон дайджеста по всем источникам. Возвращает сводку."""
    client = client or DeepSeekClient()
    if not client.configured:
        return {"ok": False, "error": "DEEPSEEK_API_KEY не настроен"}

    known_urls = {u for (u,) in db.query(NewsPost.source_url).filter(NewsPost.source_url.isnot(None)).all()}
    created = 0
    skipped = 0

    for source in settings.NEWS_SOURCES:
        try:
            items = fetch_feed(source)
        except Exception as exc:  # noqa: BLE001
            continue
        for item in items[: settings.NEWS_DIGEST_MAX_ITEMS]:
            if item["link"] in known_urls:
                skipped += 1
                continue
            try:
                result = summarize_item(client, item)
            except Exception:  # noqa: BLE001
                continue
            create_news_post(
                db,
                source_kind="world",
                title=result["title"],
                body=result["body"],
                targets=["site"],
                source_url=item["link"],
                status="pending_approval",
            )
            known_urls.add(item["link"])
            created += 1

    return {"ok": True, "created": created, "skipped": skipped, "at": datetime.now(MOSCOW).isoformat()}
