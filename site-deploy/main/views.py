from django.shortcuts import render, get_object_or_404
from django.core.paginator import Paginator
from django.utils import timezone
from django.views.decorators.cache import cache_page
import logging

from main.models import News, Project, SupportMeasure, Event, TeamMember

logger = logging.getLogger(__name__)


@cache_page(60 * 15)  # Кеширование на 15 минут
def home(request):
    """Главная страница"""

    context = {
        'news': News.objects.filter(is_published=True).prefetch_related('content_images')[:3],
        'projects': Project.objects.filter(is_active=True).prefetch_related('content_images')[:3],
        'support_measures': SupportMeasure.objects.all().prefetch_related('content_images')[:3],
        'upcoming_events': Event.objects.filter(
            status='published',
            start_date__gte=timezone.now()
        ).order_by('start_date').prefetch_related('content_images')[:3],
    }
    return render(request, 'main/home.html', context)


def about(request):
    """Страница "О нас" """
    return render(request, 'main/about.html')


def structure(request):
    """Страница "Структура ассоциации" """
    employees = TeamMember.objects.filter(is_published=True, member_type='employee').order_by('order', 'full_name').prefetch_related('content_images')
    partners = TeamMember.objects.filter(is_published=True, member_type='partner').order_by('order', 'full_name').prefetch_related('content_images')
    context = {
        'employees': employees,
        'partners': partners,
    }
    return render(request, 'main/structure.html', context)


def news_list(request):
    """Список всех новостей"""
    news_list = News.objects.filter(is_published=True).order_by('-published_at').prefetch_related('content_images')
    paginator = Paginator(news_list, 6)
    page_number = request.GET.get('page')
    news = paginator.get_page(page_number)
    return render(request, 'main/news_list.html', {'news': news})


def news_detail(request, news_id):
    """Детальная страница новости"""
    news = get_object_or_404(
        News.objects.prefetch_related('content_images'),
        id=news_id, is_published=True
    )
    other_news = News.objects.filter(is_published=True).exclude(id=news_id).prefetch_related('content_images')[:3]
    return render(request, 'main/news_detail.html', {
        'news': news,
        'other_news': other_news
    })


def projects_list(request):
    """Список проектов"""
    projects_list = Project.objects.filter(is_active=True).order_by('-start_date').prefetch_related('content_images')
    paginator = Paginator(projects_list, 6)
    page_number = request.GET.get('page')
    projects = paginator.get_page(page_number)
    return render(request, 'main/projects_list.html', {'projects': projects})


def project_detail(request, project_id):
    """Детальная страница проекта"""
    project = get_object_or_404(
        Project.objects.prefetch_related('content_images'),
        id=project_id
    )
    other_projects = Project.objects.filter(is_active=True).exclude(id=project_id).prefetch_related('content_images')[:3]
    return render(request, 'main/project_detail.html', {
        'project': project,
        'other_projects': other_projects
    })


def support_measures_list(request):
    """Список мер поддержки"""
    measures_list = SupportMeasure.objects.all().order_by('-created_at').prefetch_related('content_images')
    paginator = Paginator(measures_list, 6)
    page_number = request.GET.get('page')
    measures = paginator.get_page(page_number)
    return render(request, 'main/support_measures.html', {'measures': measures})


def events_list(request):
    """Список мероприятий"""
    # Предстоящие мероприятия с пагинацией
    upcoming_list = Event.objects.filter(
        status='published',
        start_date__gte=timezone.now()
    ).order_by('start_date').prefetch_related('content_images')
    upcoming_paginator = Paginator(upcoming_list, 6)
    upcoming_page = request.GET.get('upcoming_page')
    upcoming_events = upcoming_paginator.get_page(upcoming_page)

    # Прошедшие мероприятия с пагинацией
    past_list = Event.objects.filter(
        status='published',
        start_date__lt=timezone.now()
    ).order_by('-start_date').prefetch_related('content_images')
    past_paginator = Paginator(past_list, 6)
    past_page = request.GET.get('past_page')
    past_events = past_paginator.get_page(past_page)

    context = {
        'upcoming_events': upcoming_events,
        'past_events': past_events,
    }
    return render(request, 'main/events_list.html', context)


def event_detail(request, event_id):
    """Детальная страница мероприятия (без регистрации — Фаза 3)"""
    event = get_object_or_404(
        Event.objects.prefetch_related('content_images'),
        id=event_id, status='published'
    )
    context = {
        'event': event,
        'places_left': event.places_left(),
    }
    return render(request, 'main/event_detail.html', context)


def support_measure_detail(request, measure_id):
    """Детальная страница меры поддержки"""
    measure = get_object_or_404(
        SupportMeasure.objects.prefetch_related('content_images'),
        id=measure_id
    )

    # Другие меры поддержки для блока "Другие меры поддержки"
    other_measures = SupportMeasure.objects.exclude(id=measure_id).prefetch_related('content_images')[:3]

    context = {
        'measure': measure,
        'other_measures': other_measures,
    }
    return render(request, 'main/support_measure_detail.html', context)
