"""Публикация в Telegram-канал через Bot API (sendMessage/sendPhoto).

Требуется токен бота (@BotFather) и chat_id канала/чата.
"""

import html

import httpx

from .base import SocialPublisher


class TelegramPublisher(SocialPublisher):
    platform = "telegram"

    def __init__(self, bot_token: str, chat_id: str):
        self._token = bot_token
        self._chat_id = chat_id

    def publish(self, title: str, body: str, image_url: str | None = None, photo_bytes: bytes | None = None) -> dict:
        text = f"<b>{html.escape(title)}</b>\n\n{html.escape(body)}".strip()
        base = f"https://api.telegram.org/bot{self._token}"

        with httpx.Client(timeout=30.0) as client:
            if image_url:
                resp = client.post(
                    f"{base}/sendPhoto",
                    json={"chat_id": self._chat_id, "photo": image_url, "caption": text, "parse_mode": "HTML"},
                )
            else:
                resp = client.post(
                    f"{base}/sendMessage",
                    json={"chat_id": self._chat_id, "text": text, "parse_mode": "HTML"},
                )
            resp.raise_for_status()
            data = resp.json()

        if not data.get("ok"):
            raise RuntimeError(f"Telegram error: {data.get('description')}")

        result = data.get("result") or {}
        return {"ok": True, "message_id": result.get("message_id")}
