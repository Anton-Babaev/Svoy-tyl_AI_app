"""Публикация в Яндекс.Дзен.

ВАЖНО (состояние API на 2026 год):
У Дзена НЕТ публичного/официального REST API для программной публикации и
НЕТ OAuth-токена для автопостинга. Доступные пути:

1) Официальный RSS-импорт — Дзен сам забирает статьи из RSS-ленты канала
   (настраивается в Дзен-студии + подтверждение владения доменом; токен не
   нужен). Публикация = «материал попал в ленту», появляется с задержкой.
2) Официальный Telegram-бот @zen_sync_bot (кросспостинг).
3) Неофициальный «editor-api» через сессию браузера: повтор внутренних
   запросов веб-редактора Дзен-студии с заголовками Cookie + X-Csrf-Token,
   снятыми из DevTools после входа в https://dzen.ru/profile/editor.
   Это единственный способ программно создать черновик/публикацию без UI,
   но он не документирован, хрупкий (сессия протухает, может запросить
   капчу) и меняется без предупреждения.

Данный коннектор реализует вариант (3): создание ЧЕРНОВИКА через внутренний
editor-api. Публикация в Дзене в любом случае проходит модерацию и
подтверждается вручную в Дзен-студии, поэтому метод publish() создаёт
черновик и возвращает {"ok": True, "published": False, ...}.

Credential-поля (JSON-ключи credential_enc в реестре):
- "cookies":    объект {"SESSION_ID": "...", "zen_sso_checked": "...", ...}
                ИЛИ строка готового заголовка Cookie. Берётся из DevTools:
                Network → любой запрос к dzen.ru → Request Headers → Cookie.
- "csrf_token": строка X-Csrf-Token из того же запроса (обязательна для POST).
- "channel_id": (необязательно) id канала/автора в Дзен.

Эндпоинт editor-api не публичен и может отличаться; при необходимости его
можно переопределить через параметр конструктора draft_endpoint.
"""

import httpx

from .base import SocialPublisher

# Неофициальный внутренний endpoint веб-редактора Дзен-студии.
# Не документирован; при изменении Дзеном уточняется в DevTools
# (Network → запрос создания черновика в dzen.ru/profile/editor).
EDITOR_API_BASE = "https://dzen.ru/api/v1/editor"
DEFAULT_DRAFT_ENDPOINT = f"{EDITOR_API_BASE}/drafts"


class DzenPublisher(SocialPublisher):
    platform = "dzen"

    def __init__(
        self,
        cookies: dict | str,
        csrf_token: str,
        channel_id: str | None = None,
        draft_endpoint: str = DEFAULT_DRAFT_ENDPOINT,
    ):
        self._cookies = cookies
        self._csrf_token = csrf_token
        self._channel_id = channel_id
        self._draft_endpoint = draft_endpoint

    @staticmethod
    def _cookie_header(cookies: dict | str) -> str:
        """Приводит credential-поле cookies к строке заголовка Cookie."""
        if isinstance(cookies, str):
            return cookies
        return "; ".join(f"{name}={value}" for name, value in cookies.items())

    def publish(self, title: str, body: str, image_url: str | None = None, photo_bytes: bytes | None = None) -> dict:
        headers = {
            "Cookie": self._cookie_header(self._cookies),
            "X-Csrf-Token": self._csrf_token,
            "Accept": "application/json",
            "User-Agent": (
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
            ),
        }
        payload: dict = {
            "title": title,
            "text": body,
        }
        if self._channel_id is not None:
            payload["channel_id"] = self._channel_id
        if image_url:
            payload["image_url"] = image_url

        with httpx.Client(timeout=30.0) as client:
            resp = client.post(self._draft_endpoint, headers=headers, json=payload)
            resp.raise_for_status()
            data = resp.json()

        # editor-api возвращает статус либо в top-level полях, либо в "result".
        result = data.get("result") or data
        if result.get("error") or result.get("status") == "error":
            raise RuntimeError(
                f"Dzen editor-api error: {result.get('error') or result.get('message')}"
            )

        draft_id = result.get("draft_id") or result.get("id") or result.get("entry_id")
        return {
            "ok": True,
            "draft_id": draft_id,
            "published": False,
            "status": "draft",
            "note": "Создан черновик; публикация требует модерации в Дзен-студии",
        }
