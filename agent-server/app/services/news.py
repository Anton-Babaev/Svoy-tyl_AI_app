"""Логика новостей: создание, согласование, публикация.

Вынесено в сервис, чтобы оркестратор агента (services/agent.py) мог
создавать/согласовывать новости напрямую, без HTTP-вызовов.
"""

from sqlalchemy.orm import Session

from ..models import NewsPost, utcnow


def _normalize_rutube_iframe(value: str | None) -> str | None:
    """Если передали ссылку на видео Rutube (не iframe-код) — оборачиваем в iframe."""
    if not value:
        return None
    v = value.strip()
    if not v:
        return None
    if "<iframe" in v:
        return v
    if v.startswith("http://") or v.startswith("https://"):
        return (
            f'<iframe src="{v}" width="720" height="405" '
            'frameborder="0" allow="fullscreen" allowfullscreen></iframe>'
        )
    return v


def create_news_post(
    db: Session,
    *,
    source_kind: str = "user",
    title: str,
    body: str,
    short_text: str | None = None,
    link: str | None = None,
    vk_video_url: str | None = None,
    rutube_iframe: str | None = None,
    targets: list[str] | None = None,
    source_url: str | None = None,
    image_url: str | None = None,
    status: str = "draft",
) -> NewsPost:
    post = NewsPost(
        source_kind=source_kind,
        title=title,
        body=body,
        short_text=short_text,
        link=link,
        vk_video_url=vk_video_url,
        rutube_iframe=_normalize_rutube_iframe(rutube_iframe),
        status=status,
        targets=targets or ["site"],
        source_url=source_url,
        image_url=image_url,
    )
    db.add(post)
    db.commit()
    db.refresh(post)
    return post


def set_status(db: Session, post: NewsPost, status: str) -> NewsPost:
    post.status = status
    db.commit()
    db.refresh(post)
    return post


def publish_news(db: Session, post: NewsPost) -> NewsPost:
    """Публикация в выбранные цели (сайт + соцсети).

    Повторный вызов (retry) пропускает цели, которые уже успешно опубликованы,
    и публикует только неудавшиеся. Итоговый статус вычисляется из фактических
    результатов: published (все ok), partial (часть ok), failed (ничего не вышло).
    """
    from .social.registry import publish_post

    previous = {
        t: r for t, r in (post.published_targets or {}).items() if isinstance(r, dict)
    }
    already_ok = {t for t, r in previous.items() if r.get("ok")}
    pending = [t for t in (post.targets or []) if t not in already_ok]

    results = publish_post(db, post, only_targets=set(pending))
    merged = dict(previous)
    merged.update(results)
    post.published_targets = merged

    targets = post.targets or []
    succeeded = [t for t in targets if isinstance(merged.get(t), dict) and merged[t].get("ok")]
    if not succeeded:
        post.status = "failed"
    elif len(succeeded) < len(targets):
        post.status = "partial"
    else:
        post.status = "published"
        post.published_at = utcnow()
    db.commit()
    db.refresh(post)
    return post
