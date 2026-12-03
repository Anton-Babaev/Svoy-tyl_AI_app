"""Публикация в Одноклассники через REST API (api.ok.ru) методом mediatopic.post.

Реализует серверный вызов от имени приложения с подписью запроса ``sig``.

Credential-поля (JSON-ключи в ``SocialAccount.credential_enc``):

- ``application_key`` (str, обязательно) — публичный ключ приложения.
- ``application_secret_key`` (str, обязательно) — секретный ключ приложения.
- ``access_token`` (str, обязательно) — access token пользователя, от имени
  которого выполняется публикация.
- ``group_id`` (str | None, опционально) — id группы для публикации в ленту
  группы (post в группу). Если не задан — пост в ленту пользователя.

Как получить ключи:

- ``application_key`` / ``application_secret_key`` — в панели управления
  приложением ОК (раздел «Настройки» -> ключи приложения):
  https://apiok.ru/dev/app/
- ``access_token`` — через серверный OAuth 2.0:
  1) открыть https://connect.ok.ru/oauth/authorize (client_id, scope,
     response_type=code, redirect_uri);
  2) обменять code на token запросом к https://api.ok.ru/oauth/token.do.
  Для публикации в группу в scope нужны права ``VALUABLE_ACCESS`` и
  ``GROUP_CONTENT`` (аппрув приложения — через api-support@ok.ru).
- ``group_id`` — числовой id группы в ОК; пользователь должен иметь права на
  публикацию в неё (модератор или включённая публикация для участников).

Ограничение: публикация изображения по URL напрямую через mediatopic.post не
поддерживается — фото нужно предварительно загружать через
photosV2.getUploadUrl + photosV2.commit. Поэтому ``image_url`` игнорируется
(картинка не прикрепляется), пост публикуется текстом.
"""

import hashlib
import json

import httpx

from .base import SocialPublisher

API_URL = "https://api.ok.ru/fb.do"
FORMAT = "json"
METHOD = "mediatopic.post"


class OkPublisher(SocialPublisher):
    platform = "ok"

    def __init__(
        self,
        access_token: str,
        application_key: str,
        application_secret_key: str,
        group_id: str | None = None,
    ):
        self._access_token = access_token
        self._application_key = application_key
        self._application_secret_key = application_secret_key
        self._group_id = group_id

    @staticmethod
    def _session_secret_key(access_token: str, application_secret_key: str) -> str:
        """session_secret_key = md5(access_token + application_secret_key), в нижнем регистре."""
        return hashlib.md5(
            (access_token + application_secret_key).encode("utf-8")
        ).hexdigest()

    @staticmethod
    def _sign(params: dict, secret_key: str) -> str:
        """Подпись sig: отсортированные key=value без разделителей + secret_key, MD5 в нижнем регистре."""
        canonical = "".join(
            f"{key}={params[key]}" for key in sorted(params)
        )
        return hashlib.md5((canonical + secret_key).encode("utf-8")).hexdigest()

    def publish(self, title: str, body: str, image_url: str | None = None, photo_bytes: bytes | None = None) -> dict:
        text = f"{title}\n\n{body}".strip()
        attachment = json.dumps(
            {"media": [{"type": "text", "text": text}]},
            ensure_ascii=False,
        )

        # Параметры метода, входящие в подпись (без access_token и sig).
        params: dict = {
            "application_key": self._application_key,
            "method": METHOD,
            "format": FORMAT,
            "attachment": attachment,
        }
        if self._group_id is not None:
            params["type"] = "GROUP_THEME"
            params["gid"] = self._group_id
        else:
            params["type"] = "USER"

        session_secret = self._session_secret_key(
            self._access_token, self._application_secret_key
        )
        params["sig"] = self._sign(params, session_secret)
        # access_token передаётся в запросе, но не участвует в подписи.
        params["access_token"] = self._access_token

        with httpx.Client(timeout=30.0) as client:
            resp = client.post(API_URL, data=params)
            resp.raise_for_status()
            data = resp.json()

        if isinstance(data, dict) and data.get("error_code"):
            raise RuntimeError(
                f"OK error {data.get('error_code')}: {data.get('error_msg')}"
            )

        # В случае успеха API возвращает id созданного медиатопика
        # (либо строкой, либо в поле topic_id/response).
        topic_id = data
        if isinstance(data, dict):
            topic_id = data.get("topic_id") or data.get("response") or data.get("id")

        return {"ok": True, "topic_id": topic_id}
