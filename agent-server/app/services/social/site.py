"""Публикация новостей на сайт «Свой тыл» через его API (Фаза 3)."""

import httpx

from .base import SocialPublisher


class SitePublisher(SocialPublisher):
    platform = "site"

    def __init__(self, base_url: str, api_key: str):
        self._base_url = base_url.rstrip("/")
        self._api_key = api_key

    def publish(
        self,
        title: str,
        body: str,
        image_url: str | None = None,
        photo_bytes: bytes | None = None,
        gallery: list[bytes] | None = None,
        vk_video_url: str | None = None,
        rutube_iframe: str | None = None,
    ) -> dict:
        files: list = []
        if photo_bytes:
            files.append(("cover_image", ("cover.jpg", photo_bytes, "image/jpeg")))
        if gallery:
            for i, data in enumerate(gallery):
                files.append(("images", (f"gallery_{i}.jpg", data, "image/jpeg")))
        form = {"title": title, "content": body}
        if vk_video_url:
            form["vk_video_url"] = vk_video_url
        if rutube_iframe:
            form["rutube_iframe"] = rutube_iframe
        with httpx.Client(timeout=30.0) as client:
            resp = client.post(
                f"{self._base_url}/api/news/publish/",
                data=form,
                files=files,
                headers={"Authorization": f"Bearer {self._api_key}"},
            )
            resp.raise_for_status()
            data = resp.json()

        if not data.get("ok"):
            raise RuntimeError(data.get("error", "Ошибка публикации на сайт"))
        return {"ok": True, "news_id": data.get("id")}
