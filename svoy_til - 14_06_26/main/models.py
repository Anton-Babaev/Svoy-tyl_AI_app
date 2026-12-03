from django.db import models
from django.core.validators import FileExtensionValidator, MaxValueValidator
from django.utils import timezone
from django.contrib.contenttypes.models import ContentType
from django.contrib.contenttypes.fields import GenericForeignKey, GenericRelation
import re
import bleach


class News(models.Model):
    """Новости ассоциации"""
    title = models.CharField(max_length=200, verbose_name='Заголовок')
    content = models.TextField(verbose_name='Содержание')
    published_at = models.DateTimeField(auto_now_add=True, verbose_name='Дата публикации')
    is_published = models.BooleanField(default=True, verbose_name='Опубликовано', db_index=True)
    
    # Поля для мультимедиа
    image = models.ImageField(upload_to='news_images/', blank=True, null=True, verbose_name='Изображение новости')
    vk_video_url = models.URLField(blank=True, null=True, verbose_name='Ссылка на видео ВКонтакте', help_text='Пример: https://vk.com/video-123456789_456242424')
    rutube_iframe = models.TextField(blank=True, null=True, verbose_name='Код для вставки видео Rutube', help_text='Скопируйте полностью iframe код из Rutube (Поделиться → Код для вставки)')
    
    # GenericRelation для prefetch_related
    content_images = GenericRelation('ContentImage', related_query_name='news')
    
    class Meta:
        verbose_name = 'Новость'
        verbose_name_plural = 'Новости'
        ordering = ['-published_at']
        indexes = [
            models.Index(fields=['is_published', '-published_at']),
        ]
    
    def __str__(self):
        return self.title
    
    def get_vk_embed_url(self):
        """Получить embed ссылку для видео ВКонтакте"""
        if not self.vk_video_url:
            return None
        
        match = re.search(r'video[-_]?(\d+)[-_](\d+)', self.vk_video_url)
        if match:
            owner_id = match.group(1)
            video_id = match.group(2)
            return f'https://vk.com/video_ext.php?oid={owner_id}&id={video_id}&hd=2'
        
        match = re.search(r'oid=([-\d]+).*id=(\d+)', self.vk_video_url)
        if match:
            owner_id = match.group(1)
            video_id = match.group(2)
            return f'https://vk.com/video_ext.php?oid={owner_id}&id={video_id}&hd=2'
        
        return self.vk_video_url
    
    def get_embed_url(self):
        """Автоматически определить платформу и вернуть embed ссылку"""
        if self.vk_video_url:
            return self.get_vk_embed_url()
        return None
    
    def get_safe_rutube_iframe(self):
        """Безопасное получение iframe Rutube с санитизацией HTML"""
        if not self.rutube_iframe:
            return None
        
        # Разрешаем только iframe с ограниченными атрибутами
        allowed_tags = ['iframe']
        allowed_attrs = {
            'iframe': ['src', 'width', 'height', 'allowfullscreen', 'frameborder', 'allow', 'title']
        }
        
        # Санитизируем HTML
        clean_html = bleach.clean(
            self.rutube_iframe,
            tags=allowed_tags,
            attributes=allowed_attrs,
            strip=True
        )
        
        # Дополнительная проверка: src должен содержать rutube.ru
        if '<iframe' in clean_html:
            import re as re_module
            src_match = re_module.search(r'src=["\'](https?://[^"\']+)["\']', clean_html)
            if src_match:
                src = src_match.group(1)
                # Разрешаем только rutube.ru
                if 'rutube.ru' not in src:
                    return None
                # Убеждаемся, что src начинается с https
                if src.startswith('http://'):
                    clean_html = clean_html.replace(src, src.replace('http://', 'https://'))
                return clean_html
        
        return None

    @property
    def has_media(self):
        """Проверяет, есть ли у новости медиа-контент"""
        return bool(self.image or self.vk_video_url or self.rutube_iframe)


class SupportMeasure(models.Model):
    """Меры поддержки"""
    title = models.CharField(max_length=200, verbose_name='Название')
    description = models.TextField(verbose_name='Описание')
    image = models.ImageField(
        upload_to='support_images/',
        blank=True,
        null=True,
        verbose_name='Изображение'
    )
    document = models.FileField(
        upload_to='support_documents/',
        blank=True,
        null=True,
        verbose_name='Документ (PDF)'
    )
    created_at = models.DateTimeField(
        auto_now_add=True,
        verbose_name='Дата создания'
    )
    
    # GenericRelation для prefetch_related
    content_images = GenericRelation('ContentImage', related_query_name='support_measure')
    
    class Meta:
        verbose_name = 'Мера поддержки'
        verbose_name_plural = 'Меры поддержки'
        ordering = ['-created_at']
    
    def __str__(self):
        return self.title


class Project(models.Model):
    """Проекты ассоциации"""
    title = models.CharField(max_length=200, verbose_name='Название проекта')
    description = models.TextField(verbose_name='Описание')
    start_date = models.DateField(verbose_name='Дата начала')
    end_date = models.DateField(
        verbose_name='Дата окончания',
        blank=True,
        null=True
    )
    is_active = models.BooleanField(default=True, verbose_name='Активен', db_index=True)
    image = models.ImageField(
        upload_to='projects/',
        blank=True,
        null=True,
        verbose_name='Изображение проекта'
    )
    
    # GenericRelation для prefetch_related
    content_images = GenericRelation('ContentImage', related_query_name='project')
    
    class Meta:
        verbose_name = 'Проект'
        verbose_name_plural = 'Проекты'
        ordering = ['-start_date']
        indexes = [
            models.Index(fields=['is_active', '-start_date']),
        ]
    
    def __str__(self):
        return self.title


class Event(models.Model):
    """Модель мероприятий"""
    
    STATUS_CHOICES = [
        ('draft', 'Черновик'),
        ('published', 'Опубликовано'),
        ('completed', 'Завершено'),
        ('cancelled', 'Отменено'),
    ]
    
    title = models.CharField(
        max_length=200,
        verbose_name='Название мероприятия'
    )
    description = models.TextField(
        verbose_name='Описание'
    )
    short_description = models.TextField(
        max_length=500,
        verbose_name='Краткое описание',
        help_text='Отображается в карточке мероприятия'
    )
    
    # Дата и время
    start_date = models.DateTimeField(
        verbose_name='Дата и время начала',
        db_index=True
    )
    end_date = models.DateTimeField(
        verbose_name='Дата и время окончания'
    )
    registration_deadline = models.DateTimeField(
        verbose_name='Крайний срок регистрации',
        null=True,
        blank=True
    )
    
    # Место проведения
    location = models.CharField(
        max_length=255,
        verbose_name='Место проведения'
    )
    address = models.CharField(
        max_length=500,
        verbose_name='Адрес',
        blank=True
    )
    
    # Вместимость
    max_participants = models.PositiveIntegerField(
        default=0,
        verbose_name='Максимум участников',
        help_text='0 - без ограничений'
    )
    current_participants = models.PositiveIntegerField(
        default=0,
        verbose_name='Текущее количество участников'
    )
    
    # Статус
    status = models.CharField(
        max_length=20,
        choices=STATUS_CHOICES,
        default='draft',
        verbose_name='Статус',
        db_index=True
    )
    
    # Изображение
    image = models.ImageField(
        upload_to='events/',
        blank=True,
        null=True,
        verbose_name='Изображение мероприятия'
    )
    
    # Ссылки
    rutube_iframe = models.TextField(
        blank=True,
        null=True,
        verbose_name='Код для вставки видео Rutube',
        help_text='Скопируйте полностью iframe код из Rutube (Поделиться → Код для вставки)'
    )
    
    # Дополнительно
    created_at = models.DateTimeField(
        auto_now_add=True,
        verbose_name='Дата создания'
    )
    updated_at = models.DateTimeField(
        auto_now=True,
        verbose_name='Дата обновления'
    )
    
    # GenericRelation для prefetch_related
    content_images = GenericRelation('ContentImage', related_query_name='event')
    
    class Meta:
        verbose_name = 'Мероприятие'
        verbose_name_plural = 'Мероприятия'
        ordering = ['start_date']
        indexes = [
            models.Index(fields=['status', 'start_date']),
        ]
    
    def __str__(self):
        return f"{self.title} - {self.start_date.strftime('%d.%m.%Y %H:%M')}"
    
    def is_registration_open(self):
        """Проверяет, открыта ли регистрация"""
        if self.status != 'published':
            return False
        if self.registration_deadline and self.registration_deadline < timezone.now():
            return False
        if self.max_participants > 0 and self.current_participants >= self.max_participants:
            return False
        return True
    
    def places_left(self):
        """Возвращает количество свободных мест"""
        if self.max_participants == 0:
            return None
        return self.max_participants - self.current_participants
    
    def get_safe_rutube_iframe(self):
        """Безопасное получение iframe Rutube с санитизацией HTML"""
        if not self.rutube_iframe:
            return None
        
        # Разрешаем только iframe с ограниченными атрибутами
        allowed_tags = ['iframe']
        allowed_attrs = {
            'iframe': ['src', 'width', 'height', 'allowfullscreen', 'frameborder', 'allow', 'title']
        }
        
        # Санитизируем HTML
        clean_html = bleach.clean(
            self.rutube_iframe,
            tags=allowed_tags,
            attributes=allowed_attrs,
            strip=True
        )
        
        # Дополнительная проверка: src должен содержать rutube.ru
        if '<iframe' in clean_html:
            import re as re_module
            src_match = re_module.search(r'src=["\'](https?://[^"\']+)["\']', clean_html)
            if src_match:
                src = src_match.group(1)
                # Разрешаем только rutube.ru
                if 'rutube.ru' not in src:
                    return None
                # Убеждаемся, что src начинается с https
                if src.startswith('http://'):
                    clean_html = clean_html.replace(src, src.replace('http://', 'https://'))
                return clean_html
        
        return None


class EventRegistration(models.Model):
    """Регистрация участников на мероприятия"""
    
    STATUS_CHOICES = [
        ('registered', 'Зарегистрирован'),
        ('confirmed', 'Подтвержден'),
        ('cancelled', 'Отменен'),
        ('attended', 'Посетил'),
    ]
    
    event = models.ForeignKey(
        Event,
        on_delete=models.CASCADE,
        related_name='registrations',
        verbose_name='Мероприятие',
        db_index=True
    )
    member = models.ForeignKey(
        'members.Member',
        on_delete=models.CASCADE,
        related_name='event_registrations',
        verbose_name='Участник',
        db_index=True
    )
    
    status = models.CharField(
        max_length=20,
        choices=STATUS_CHOICES,
        default='registered',
        verbose_name='Статус'
    )
    
    registered_at = models.DateTimeField(
        auto_now_add=True,
        verbose_name='Дата регистрации'
    )
    
    comment = models.TextField(
        blank=True,
        verbose_name='Комментарий'
    )
    
    class Meta:
        verbose_name = 'Регистрация на мероприятие'
        verbose_name_plural = 'Регистрации на мероприятия'
        unique_together = ['event', 'member']
        indexes = [
            models.Index(fields=['event', 'member']),
        ]
    
    def __str__(self):
        status_display = self.get_status_display()
        return f"{self.member.company_name} - {self.event.title} ({status_display})"


class ContentImage(models.Model):
    """Изображения для вставки в текст новостей, проектов, мероприятий, мер поддержки"""
    
    content_type = models.ForeignKey(ContentType, on_delete=models.CASCADE, verbose_name='Тип контента', db_index=True)
    object_id = models.PositiveIntegerField(verbose_name='ID объекта', db_index=True)
    content_object = GenericForeignKey('content_type', 'object_id')
    
    image = models.ImageField(upload_to='content_images/', verbose_name='Изображение')
    caption = models.CharField(max_length=500, blank=True, verbose_name='Подпись к фото')
    order = models.PositiveIntegerField(default=0, verbose_name='Порядок отображения')
    uploaded_at = models.DateTimeField(auto_now_add=True, verbose_name='Дата загрузки')
    
    class Meta:
        verbose_name = 'Изображение для контента'
        verbose_name_plural = 'Изображения для контента'
        ordering = ['order', 'uploaded_at']
        indexes = [
            models.Index(fields=['content_type', 'object_id']),
        ]
    
    def __str__(self):
        return f"{self.content_type} - {self.image.name}"


class TeamMember(models.Model):
    """Сотрудники и ключевые партнёры для страницы Структура ассоциации"""

    MEMBER_TYPE_CHOICES = [
        ('employee', 'Сотрудник'),
        ('partner', 'Ключевой партнёр'),
    ]

    member_type = models.CharField(
        max_length=20,
        choices=MEMBER_TYPE_CHOICES,
        default='employee',
        verbose_name='Тип',
        db_index=True
    )

    full_name = models.CharField(
        max_length=255,
        verbose_name='ФИО'
    )

    position = models.CharField(
        max_length=255,
        verbose_name='Должность'
    )

    description = models.TextField(
        verbose_name='Описание',
        blank=True,
        help_text='Краткая информация о сотруднике/партнёре'
    )

    photo = models.ImageField(
        upload_to='team_photos/',
        verbose_name='Фото',
        blank=True,
        null=True
    )

    website = models.URLField(
        verbose_name='Ссылка на сайт',
        blank=True,
        null=True,
        help_text='Например: https://example.com'
    )

    order = models.PositiveIntegerField(
        default=0,
        verbose_name='Порядок отображения'
    )

    is_published = models.BooleanField(
        default=True,
        verbose_name='Опубликовано',
        db_index=True
    )

    created_at = models.DateTimeField(
            auto_now_add=True,
            verbose_name='Дата создания'
        )

        # GenericRelation для prefetch_related
    content_images = GenericRelation('ContentImage', related_query_name='teammember')

    class Meta:
        verbose_name = 'Сотрудник/Партнёр'
        verbose_name_plural = 'Сотрудники и партнёры'
        ordering = ['member_type', 'order', 'full_name']
        indexes = [
            models.Index(fields=['member_type', 'is_published', 'order']),
        ]

    def __str__(self):
        return f"{self.full_name} - {self.position}"
    