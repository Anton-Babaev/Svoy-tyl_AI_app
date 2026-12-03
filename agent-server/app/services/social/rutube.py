"""Коннектор публикации на Rutube (видеохостинг).

ВАЖНО — ограничения платформы (актуально на 2026 год):

1. Rutube — это видеохостинг: текстовых постов/новостей «на стене» канала у него
   НЕТ. Единственный тип публикуемого контента — видео. Поэтому метод
   ``publish()`` (текстовая новость) здесь честно выбрасывает ``RuntimeError`` с
   объяснением, а реально выполнимая операция вынесена в метод
   ``upload_video()`` (загрузка видео «по URL»).

2. Публичного REST API для сторонних разработчиков нет. Официальный
   PHP-клиент ``rutube/php-api-client`` заархивирован и не обновляется с 2016 г.,
   документация ``dev.rutube.ru`` недоступна (404). Доступ к API предоставляется
   только партнёрам по договорённости, поэтому ``upload_video()`` реализован на
   основе legacy-эндпоинта и помечен как «неофициальный / партнёрский» — без
   партнёрского токена он работать не будет.

Credential-поля (JSON-ключи, которые нужно хранить в реестре):

* ``access_token`` (обязательное) — access-токен API. Передаётся в заголовке
  ``Authorization: Bearer <token>`` (старый формат — ``Token <token>``).
  Публичной OAuth-выдачи (client_id/client_secret) для сторонних разработчиков
  нет: токен выдаёт только партнёрский отдел Rutube (https://rutube.ru) по
  договору. Как получить: обратиться в поддержку/партнёрский кабинет Rutube.
* ``category_id`` (опционально) — ID категории видео; по умолчанию 13 («Прочее»).
* ``is_hidden`` (опционально) — 0/1; 1 — видео скрыто до ручной публикации
  (по умолчанию скрыто), 0 — опубликовать сразу.
* ``callback_url`` / ``errback_url`` (опционально) — URL, куда Rutube сообщит
  статус обработки / ошибку после загрузки и конвертации.

Источники:
* https://github.com/rutube/php-api-client (архив официального клиента)
* https://rutube.github.io/php-api-client/class-Rutube.Video.html (legacy-методы)
* https://github.com/orgs/community/discussions/165690 (обсуждение публичности API)
"""

from __future__ import annotations

import httpx

from .base import SocialPublisher


class RutubePublisher(SocialPublisher):
    """Издатель для Rutube.

    Rutube поддерживает только видео; текстовых постов нет, публичного API нет.
    ``publish()`` честно сообщает об этом исключением, а реально возможная
    операция — ``upload_video()`` (загрузка ролика по URL) — реализована на
    legacy/партнёрском эндпоинте и требует ``access_token`` от Rutube.
    """

    platform = "rutube"

    #: Legacy/партнёрский base URL API (может быть переопределён конструктором).
    API_BASE = "https://rutube.ru/api"

    #: Категория видео по умолчанию (13 — «Прочее» в legacy-справочнике).
    DEFAULT_CATEGORY_ID = 13

    def __init__(
        self,
        access_token: str,
        category_id: int = DEFAULT_CATEGORY_ID,
        is_hidden: int = 1,
        callback_url: str | None = None,
        errback_url: str | None = None,
        api_base: str | None = None,
    ):
        self._token = access_token
        self._category_id = category_id
        self._is_hidden = is_hidden
        self._callback_url = callback_url
        self._errback_url = errback_url
        self._api_base = (api_base or self.API_BASE).rstrip("/")

    def publish(self, title: str, body: str, image_url: str | None = None, photo_bytes: bytes | None = None) -> dict:
        """Публикация текстового поста/новости.

        Rutube — видеохостинг и не поддерживает текстовые посты, поэтому метод
        намеренно выбрасывает исключение с ясным сообщением (это ожидаемое,
        честное поведение; в реестре оно будет отражено как ``{"ok": False}``).
        """
        raise RuntimeError(
            "Rutube не поддерживает текстовые посты/новости — только видео. "
            "Используйте метод upload_video() с URL видеофайла (требуется "
            "партнёрский access_token)."
        )

    def upload_video(
        self,
        video_url: str,
        title: str,
        description: str | None = None,
    ) -> dict:
        """Загружает видео на Rutube «по URL» (legacy/партнёрский метод).

        Rutube сам скачивает ролик по переданной ссылке и возвращает ``video_id``.
        ВНИМАНИЕ: метод основан на legacy-эндпоинте заархивированного
        официального клиента и работает только при наличии партнёрского токена.

        Возвращает ``{"ok": True, "video_id": <id>}`` либо выбрасывает
        ``RuntimeError`` с текстом ошибки API.
        """
        params: dict = {
            "url": video_url,
            "title": title,
            "is_hidden": self._is_hidden,
            "category_id": self._category_id,
        }
        if description:
            params["description"] = description
        if self._callback_url:
            params["callback_url"] = self._callback_url
        if self._errback_url:
            params["errback_url"] = self._errback_url

        headers = {"Authorization": f"Bearer {self._token}"}

        with httpx.Client(timeout=60.0) as client:
            resp = client.post(f"{self._api_base}/video/", data=params, headers=headers)
            resp.raise_for_status()
            data = resp.json()

        # Legacy-ответ при ошибке содержит "error_code"/"error_message".
        if data.get("error_code") or data.get("error"):
            detail = data.get("error_message") or data.get("error")
            raise RuntimeError(f"Rutube error {data.get('error_code')}: {detail}")

        video_id = data.get("video_id")
        return {"ok": True, "video_id": video_id}
