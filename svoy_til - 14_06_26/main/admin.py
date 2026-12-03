from django.contrib import admin
from django.contrib.contenttypes.admin import GenericTabularInline
from django.contrib import messages
from django.db import transaction
from .models import News, SupportMeasure, Project, Event, EventRegistration, ContentImage, TeamMember
from django.utils.html import format_html


class ContentImageInline(GenericTabularInline):
    model = ContentImage
    extra = 1
    fields = ['image', 'caption', 'order']
    ordering = ['order']
    ct_field = 'content_type'
    ct_fk_field = 'object_id'


@admin.register(News)
class NewsAdmin(admin.ModelAdmin):
    list_display = ['title', 'published_at', 'is_published', 'has_media_display']
    list_filter = ['is_published', 'published_at']
    search_fields = ['title', 'content']
    inlines = [ContentImageInline]

    def has_media_display(self, obj):
        return obj.has_media
    has_media_display.boolean = True
    has_media_display.short_description = 'Медиа'

    fieldsets = (
        ('Основная информация', {
            'fields': ('title', 'content', 'is_published')
        }),
        ('Изображение', {
            'fields': ('image',),
            'classes': ('collapse',),
            'description': 'Загрузите изображение для новости (оптимальный размер: 800x600px)'
        }),
        ('Видео', {
            'fields': ('vk_video_url', 'rutube_iframe'),
            'classes': ('collapse',),
            'description': 'Для VK: вставьте ссылку на видео. Для Rutube: скопируйте полный iframe код (Поделиться → Код для вставки)'
        }),
    )


@admin.register(SupportMeasure)
class SupportMeasureAdmin(admin.ModelAdmin):
    list_display = ['title', 'created_at']
    search_fields = ['title']
    inlines = [ContentImageInline]
    
    fieldsets = (
        ('Основная информация', {
            'fields': ('title', 'description')
        }),
        ('Изображение', {
            'fields': ('image',),
            'classes': ('collapse',),
            'description': 'Загрузите изображение для меры поддержки'
        }),
        ('Документ', {
            'fields': ('document',),
            'classes': ('collapse',),
        }),
    )


@admin.register(Project)
class ProjectAdmin(admin.ModelAdmin):
    list_display = ['title', 'start_date', 'end_date', 'is_active']
    list_filter = ['is_active', 'start_date']
    search_fields = ['title']
    inlines = [ContentImageInline]


@admin.register(Event)
class EventAdmin(admin.ModelAdmin):
    list_display = ['title', 'start_date', 'end_date', 'status', 'current_participants', 'max_participants']
    list_filter = ['status', 'start_date']
    search_fields = ['title', 'description']
    inlines = [ContentImageInline]

    fieldsets = (
        ('Основная информация', {
            'fields': ('title', 'short_description', 'description', 'status')
        }),
        ('Дата и время', {
            'fields': ('start_date', 'end_date', 'registration_deadline')
        }),
        ('Место проведения', {
            'fields': ('location', 'address')
        }),
        ('Участники', {
            'fields': ('max_participants', 'current_participants')
        }),
        ('Медиа', {
            'fields': ('image', 'rutube_iframe')
        }),
    )

    def save_model(self, request, obj, form, change):
        super().save_model(request, obj, form, change)


@admin.register(TeamMember)
class TeamMemberAdmin(admin.ModelAdmin):
    list_display = ['full_name', 'position', 'member_type', 'order', 'is_published']
    list_filter = ['member_type', 'is_published']
    search_fields = ['full_name', 'position', 'description']
    list_editable = ['order', 'is_published']
    
    fieldsets = (
        ('Тип', {
            'fields': ('member_type',)
        }),
        ('Основная информация', {
            'fields': ('full_name', 'position', 'description')
        }),
        ('Медиа', {
            'fields': ('photo', 'website')
        }),
        ('Настройки отображения', {
            'fields': ('order', 'is_published')
        }),
    )


@admin.register(EventRegistration)
class EventRegistrationAdmin(admin.ModelAdmin):
    list_display = ['event', 'member', 'status', 'registered_at']
    list_filter = ['status', 'event']
    search_fields = ['member__company_name', 'event__title']
    readonly_fields = ['registered_at']  # Запрещаем редактирование даты регистрации

    actions = ['confirm_registrations', 'cancel_registrations']

    def confirm_registrations(self, request, queryset):
        count = 0
        for reg in queryset:
            if reg.status == 'registered':
                reg.status = 'confirmed'
                reg.save()
                count += 1
        self.message_user(request, f'{count} регистраций подтверждено')
    confirm_registrations.short_description = 'Подтвердить выбранные регистрации'

    def cancel_registrations(self, request, queryset):
        count = 0
        for reg in queryset:
            if reg.status in ['registered', 'confirmed']:
                with transaction.atomic():
                    event = Event.objects.select_for_update().get(id=reg.event_id)
                    if event.current_participants > 0:
                        event.current_participants -= 1
                        event.save()
                    reg.status = 'cancelled'
                    reg.save()
                    count += 1
        self.message_user(request, f'{count} регистраций отменено')
    cancel_registrations.short_description = 'Отменить выбранные регистрации'
