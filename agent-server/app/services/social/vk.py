"""Публикация во ВКонтакте через метод wall.post.

Требуется access_token standalone-приложения VK (vk.com/dev).
Поддерживает прикрепление обложки (photo_bytes) через photos.getWallUploadServer.
"""

import logging

import httpx

from .base import SocialPublisher

log = logging.getLogger("app.social.vk")


class VkPublisher(SocialPublisher):
    platform = "vk"

    def __init__(self, access_token: str, owner_id: int | None = None, api_version: str = "5.199"):
        self._token = access_token
        self._owner_id = owner_id  # отрицательный ID группы/сообщества, если нужно
        self._version = api_version

    def _api(self, method: str, **params) -> dict:
        data = {"access_token": self._token, "v": self._version, **params}
        with httpx.Client(timeout=30.0) as client:
            resp = client.post(f"https://api.vk.com/method/{method}", data=data)
            resp.raise_for_status()
            result = resp.json()
        if result.get("error"):
            err = result["error"]
            raise RuntimeError(f"VK error {err.get('error_code')}: {err.get('error_msg')}")
        return result

    def publish(
        self,
        title: str,
        body: str,
        image_url: str | None = None,
        photo_bytes: bytes | None = None,
        guid: str | None = None,
    ) -> dict:
        message = f"{title}\n\n{body}".strip()
        params: dict = {
            "message": message,
        }
        if guid:
            # Идемпотентность: повторный wall.post с тем же guid не создаёт дубль.
            params["guid"] = guid
        if self._owner_id is not None:
            params["owner_id"] = self._owner_id
            params["from_group"] = 1  # публиковать от имени группы

        attachment = self._upload_photo(photo_bytes) if photo_bytes else None
        if attachment:
            params["attachments"] = attachment

        data = self._api("wall.post", **params)
        post_id = (data.get("response") or {}).get("post_id")
        return {"ok": True, "post_id": post_id, "photo": bool(attachment)}

    def _upload_photo(self, photo_bytes: bytes) -> str | None:
        """Загружает фото на стену и возвращает attachment (photo{owner}_{id}) или None."""
        try:
            group_id = abs(self._owner_id) if self._owner_id else None

            up_params: dict = {}
            if group_id:
                up_params["group_id"] = group_id
            up = self._api("photos.getWallUploadServer", **up_params)
            upload_url = up["response"]["upload_url"]

            with httpx.Client(timeout=60.0) as client:
                resp = client.post(
                    upload_url,
                    files={"photo": ("cover.jpg", photo_bytes, "image/jpeg")},
                )
                resp.raise_for_status()
                uploaded = resp.json()

            save_params: dict = {
                "server": uploaded["server"],
                "photo": uploaded["photo"],
                "hash": uploaded["hash"],
            }
            if group_id:
                save_params["group_id"] = group_id
            saved = self._api("photos.saveWallPhoto", **save_params)

            photo = saved["response"][0]
            return f"photo{photo['owner_id']}_{photo['id']}"
        except Exception as exc:  # noqa: BLE001
            # Фото не загрузилось — публикуем пост без него, но логируем причину
            log.warning("VK: не удалось загрузить фото (owner_id=%s): %s", self._owner_id, exc)
            return None
