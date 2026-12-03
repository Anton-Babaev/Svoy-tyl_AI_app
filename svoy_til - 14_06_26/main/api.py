"""API публикации контента с сервера агента (по контракту, см. docs/contract.md).

Каждый эндпоинт принимает multipart-запрос:
- текстовые поля через form-data;
- файлы: cover_image/image/photo (обложка), images (галерея), document (PDF).
Авторизация: заголовок Authorization: Bearer <SITE_API_KEY>.
"""

import hmac
from datetime import datetime

from django.conf import settings
from django.contrib.contenttypes.models import ContentType
from django.http import JsonResponse
from django.views.decorators.csrf import csrf_exempt
from django.views.decorators.http import require_GET, require_POST

from main.models import ContentImage, Event, News, Project, SupportMeasure, TeamMember


def _authorized(request) -> bool:
    auth = request.headers.get('Authorization', '')
    token = auth.removeprefix('Bearer ').strip()
    # Сравнение с постоянным временем (защита от timing-атаки по SITE_API_KEY)
    return bool(settings.SITE_API_KEY) and hmac.compare_digest(token, settings.SITE_API_KEY)


def _unauthorized() -> JsonResponse:
    return JsonResponse({'ok': False, 'error': 'unauthorized'}, status=401)


def _field(request, name, default=None):
    v = request.POST.get(name)
    return (v.strip() if v else default)


def _int(request, name, default=0):
    try:
        return int(_field(request, name) or default)
    except (TypeError, ValueError):
        return default


def _dt(s):
    """ISO-строка → datetime (или None)."""
    if not s:
        return None
    try:
        return datetime.fromisoformat(s)
    except ValueError:
        return None


def _attach_gallery(obj, files) -> int:
    """Прикрепляет файлы галереи к объекту (ContentImage). Возвращает число добавленных."""
    ct = ContentType.objects.get_for_model(obj)
    n = 0
    for i, f in enumerate(files):
        ContentImage.objects.create(content_type=ct, object_id=obj.pk, image=f, order=i)
        n += 1
    return n


# ---------------------------------------------------------------------------
# Новости
# ---------------------------------------------------------------------------
@csrf_exempt
@require_POST
def publish_news(request):
    if not _authorized(request):
        return _unauthorized()
    title = _field(request, 'title') or ''
    content = _field(request, 'content') or ''
    if not title or not content:
        return JsonResponse({'ok': False, 'error': 'title and content required'}, status=400)
    news = News.objects.create(
        title=title[:200],
        content=content,
        is_published=True,
        image=request.FILES.get('cover_image'),
        vk_video_url=(_field(request, 'vk_video_url') or None),
        rutube_iframe=(_field(request, 'rutube_iframe') or None),
    )
    n = _attach_gallery(news, request.FILES.getlist('images'))
    return JsonResponse({'ok': True, 'id': news.id, 'gallery': n})


# ---------------------------------------------------------------------------
# Мероприятия
# ---------------------------------------------------------------------------
@csrf_exempt
@require_POST
def create_event(request):
    if not _authorized(request):
        return _unauthorized()
    title = _field(request, 'title') or ''
    description = _field(request, 'description') or ''
    location = _field(request, 'location') or ''
    start_date = _dt(_field(request, 'start_date'))
    end_date = _dt(_field(request, 'end_date'))
    if not (title and description and location and start_date and end_date):
        return JsonResponse({'ok': False, 'error': 'required fields missing'}, status=400)
    event = Event.objects.create(
        title=title[:200],
        description=description,
        short_description=(_field(request, 'short_description') or '')[:500],
        start_date=start_date,
        end_date=end_date,
        location=location[:255],
        address=(_field(request, 'address') or ''),
        registration_deadline=_dt(_field(request, 'registration_deadline')),
        max_participants=_int(request, 'max_participants'),
        status='published',
        image=request.FILES.get('image'),
        rutube_iframe=(_field(request, 'rutube_iframe') or None),
    )
    n = _attach_gallery(event, request.FILES.getlist('images'))
    return JsonResponse({'ok': True, 'id': event.id, 'gallery': n})


# ---------------------------------------------------------------------------
# Проекты
# ---------------------------------------------------------------------------
@csrf_exempt
@require_POST
def create_project(request):
    if not _authorized(request):
        return _unauthorized()
    title = _field(request, 'title') or ''
    description = _field(request, 'description') or ''
    start_date = _dt(_field(request, 'start_date'))
    if not (title and description and start_date):
        return JsonResponse({'ok': False, 'error': 'required fields missing'}, status=400)
    end_date = _dt(_field(request, 'end_date'))
    project = Project.objects.create(
        title=title[:200],
        description=description,
        start_date=start_date.date(),
        end_date=end_date.date() if end_date else None,
        is_active=(_field(request, 'is_active', 'true').lower() != 'false'),
        image=request.FILES.get('image'),
    )
    n = _attach_gallery(project, request.FILES.getlist('images'))
    return JsonResponse({'ok': True, 'id': project.id, 'gallery': n})


# ---------------------------------------------------------------------------
# Меры поддержки
# ---------------------------------------------------------------------------
@csrf_exempt
@require_POST
def create_support_measure(request):
    if not _authorized(request):
        return _unauthorized()
    title = _field(request, 'title') or ''
    description = _field(request, 'description') or ''
    if not (title and description):
        return JsonResponse({'ok': False, 'error': 'required fields missing'}, status=400)
    measure = SupportMeasure.objects.create(
        title=title[:200],
        description=description,
        image=request.FILES.get('image'),
        document=request.FILES.get('document'),
    )
    n = _attach_gallery(measure, request.FILES.getlist('images'))
    return JsonResponse({'ok': True, 'id': measure.id, 'gallery': n})


# ---------------------------------------------------------------------------
# Структура (люди)
# ---------------------------------------------------------------------------
@csrf_exempt
@require_POST
def add_team_member(request):
    if not _authorized(request):
        return _unauthorized()
    full_name = _field(request, 'full_name') or ''
    position = _field(request, 'position') or ''
    if not (full_name and position):
        return JsonResponse({'ok': False, 'error': 'full_name and position required'}, status=400)
    member_type = _field(request, 'member_type', 'employee')
    if member_type not in ('employee', 'partner'):
        member_type = 'employee'
    member = TeamMember.objects.create(
        member_type=member_type,
        full_name=full_name[:255],
        position=position[:255],
        description=(_field(request, 'description') or ''),
        photo=request.FILES.get('photo'),
        website=(_field(request, 'website') or None),
        order=_int(request, 'order'),
        is_published=True,
    )
    n = _attach_gallery(member, request.FILES.getlist('images'))
    return JsonResponse({'ok': True, 'id': member.id, 'gallery': n})


# ---------------------------------------------------------------------------
# Публичный список мероприятий (для подтягивания в личный календарь агента)
# ---------------------------------------------------------------------------
@require_GET
def list_events(request):
    """Опубликованные мероприятия (без авторизации) для отображения в календаре."""
    events = Event.objects.filter(status='published').order_by('start_date')
    data = [
        {
            'id': e.id,
            'title': e.title,
            'description': e.short_description or '',
            'start_date': e.start_date.isoformat() if e.start_date else None,
            'end_date': e.end_date.isoformat() if e.end_date else None,
            'location': e.location or '',
        }
        for e in events
    ]
    return JsonResponse({'ok': True, 'events': data})
