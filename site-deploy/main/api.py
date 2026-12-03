"""API для публикации контента с сервера агента (Фаза 3).

Сервер агента отправляет POST /api/news/publish/ с заголовком
Authorization: Bearer <SITE_API_KEY> и JSON {"title": ..., "body": ...}.
"""

import json

from django.conf import settings
from django.http import JsonResponse
from django.views.decorators.csrf import csrf_exempt
from django.views.decorators.http import require_POST

from main.models import News


@csrf_exempt
@require_POST
def publish_news(request):
    """Создаёт опубликованную новость на сайте (вызывается сервером агента)."""
    auth = request.headers.get('Authorization', '')
    token = auth.removeprefix('Bearer ').strip()
    if not settings.SITE_API_KEY or token != settings.SITE_API_KEY:
        return JsonResponse({'ok': False, 'error': 'unauthorized'}, status=401)

    try:
        data = json.loads(request.body or '{}')
    except json.JSONDecodeError:
        return JsonResponse({'ok': False, 'error': 'invalid json'}, status=400)

    title = (data.get('title') or '').strip()
    body = (data.get('body') or '').strip()
    if not title or not body:
        return JsonResponse({'ok': False, 'error': 'title and body required'}, status=400)

    news = News.objects.create(
        title=title[:200],
        content=body,
        is_published=True,
    )
    return JsonResponse({'ok': True, 'id': news.id})
