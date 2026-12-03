"""Реестр издателей: связывает учётные записи (SocialAccount) с коннекторами."""

import json

from sqlalchemy.orm import Session

from ...config import get_settings
from ...models import NewsImage, NewsPost, SocialAccount
from ...security import decrypt_text
from .base import SocialPublisher
from .dzen import DzenPublisher
from .ok import OkPublisher
from .rutube import RutubePublisher
from .site import SitePublisher
from .telegram import TelegramPublisher
from .vk import VkPublisher

settings = get_settings()


def publisher_for(account: SocialAccount) -> SocialPublisher | None:
    """Создаёт издателя по учётной записи (расшифровывая токен)."""
    creds = json.loads(decrypt_text(account.credential_enc))
    if account.platform == "vk":
        return VkPublisher(
            access_token=creds["access_token"],
            owner_id=creds.get("owner_id"),
        )
    if account.platform == "telegram":
        return TelegramPublisher(
            bot_token=creds["bot_token"],
            chat_id=creds["chat_id"],
        )
    if account.platform == "ok":
        return OkPublisher(
            access_token=creds["access_token"],
            application_key=creds["application_key"],
            application_secret_key=creds["application_secret_key"],
            group_id=creds.get("group_id"),
        )
    if account.platform == "dzen":
        return DzenPublisher(
            cookies=creds["cookies"],
            csrf_token=creds["csrf_token"],
            channel_id=creds.get("channel_id"),
        )
    if account.platform == "rutube":
        return RutubePublisher(
            access_token=creds["access_token"],
            category_id=creds.get("category_id", 13),
            is_hidden=creds.get("is_hidden", 1),
            callback_url=creds.get("callback_url"),
            errback_url=creds.get("errback_url"),
        )
    return None


def publish_post(db: Session, post: NewsPost, only_targets: set[str] | None = None) -> dict:
    """Публикует новость в цели из post.targets (либо только в only_targets).

    Возвращает результат по каждой цели вида {"<target>": {"ok": bool, ...}}.
    """
    accounts = {
        a.platform: a
        for a in db.query(SocialAccount).filter(SocialAccount.enabled.is_(True)).all()
    }

    # Байты обложки (для прикрепления к посту в соцсетях)
    photo_bytes = _cover_bytes(db, post)
    # Байты галереи (для публикации на сайт)
    gallery_bytes = _gallery_bytes(db, post)

    targets = [
        t for t in (post.targets or []) if only_targets is None or t in only_targets
    ]

    results: dict = {}
    for target in targets:
        if target == "site":
            if not settings.SITE_API_URL or not settings.SITE_API_KEY:
                results["site"] = {"ok": False, "error": "SITE_API_URL/SITE_API_KEY не настроены"}
                continue
            publisher = SitePublisher(settings.SITE_API_URL, settings.SITE_API_KEY)
            try:
                results["site"] = publisher.publish(
                    post.title, post.body,
                    image_url=post.image_url,
                    photo_bytes=photo_bytes,
                    gallery=gallery_bytes,
                    vk_video_url=post.vk_video_url,
                    rutube_iframe=post.rutube_iframe,
                )
            except Exception as exc:  # noqa: BLE001
                results["site"] = {"ok": False, "error": str(exc)}
            continue
        account = accounts.get(target)
        if account is None:
            results[target] = {"ok": False, "error": "Нет настроенной учётной записи"}
            continue
        publisher = publisher_for(account)
        if publisher is None:
            results[target] = {"ok": False, "error": f"Платформа {target} пока не поддерживается"}
            continue
        try:
            # В соцсети шлём короткий текст (превью), а не полный — по контракту
            text = post.short_text or post.body
            kwargs: dict = {"image_url": post.image_url, "photo_bytes": photo_bytes}
            if target == "vk":
                # Стабильный guid для идемпотентной публикации в VK (защита от дублей)
                kwargs["guid"] = f"news-{post.id}"
            results[target] = publisher.publish(post.title, text, **kwargs)
        except Exception as exc:  # noqa: BLE001
            results[target] = {"ok": False, "error": str(exc)}
    return results


def _cover_bytes(db: Session, post: NewsPost) -> bytes | None:
    """Читает байты обложки (NewsImage.is_cover=True) с диска, если есть."""
    cover = (
        db.query(NewsImage)
        .filter(NewsImage.news_id == post.id, NewsImage.is_cover.is_(True))
        .first()
    )
    if cover is None:
        return None
    try:
        with open(cover.file_path, "rb") as f:
            return f.read()
    except OSError:
        return None


def _gallery_bytes(db: Session, post: NewsPost) -> list[bytes]:
    """Читает байты всех изображений галереи (is_cover=False), по порядку."""
    images = (
        db.query(NewsImage)
        .filter(NewsImage.news_id == post.id, NewsImage.is_cover.is_(False))
        .order_by(NewsImage.order)
        .all()
    )
    result: list[bytes] = []
    for img in images:
        try:
            with open(img.file_path, "rb") as f:
                result.append(f.read())
        except OSError:
            continue
    return result
