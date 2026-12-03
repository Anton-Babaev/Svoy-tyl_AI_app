"""Базовый интерфейс издателя постов в соцсеть."""

from abc import ABC, abstractmethod


class SocialPublisher(ABC):
    """Единый интерфейс публикации поста на платформе."""

    platform: str = ""

    @abstractmethod
    def publish(
        self,
        title: str,
        body: str,
        image_url: str | None = None,
        photo_bytes: bytes | None = None,
    ) -> dict:
        """Публикует пост и возвращает dict вида {"ok": bool, ...идентификатор...}.

        photo_bytes — байты изображения (обложки) для прикрепления к посту.
        """
        raise NotImplementedError
