from django.urls import path
from . import views
from . import api

urlpatterns = [
    path('', views.home, name='home'),
    path('about/', views.about, name='about'),
    path('structure/', views.structure, name='structure'),
    path('news/', views.news_list, name='news_list'),
    path('news/<int:news_id>/', views.news_detail, name='news_detail'),
    path('projects/', views.projects_list, name='projects_list'),
    path('projects/<int:project_id>/', views.project_detail, name='project_detail'),
    path('support/', views.support_measures_list, name='support_measures'),
    path('support/<int:measure_id>/', views.support_measure_detail, name='support_measure_detail'),
    path('events/', views.events_list, name='events_list'),
    path('events/<int:event_id>/', views.event_detail, name='event_detail'),
    # Регистрация на мероприятия отключена (Фаза 3) — routes register/cancel удалены.
    # API публикации контента с сервера агента (по контракту)
    path('api/news/publish/', api.publish_news, name='api_publish_news'),
    path('api/events/', api.create_event, name='api_create_event'),
    path('api/events/list/', api.list_events, name='api_list_events'),
    path('api/projects/', api.create_project, name='api_create_project'),
    path('api/support-measures/', api.create_support_measure, name='api_create_support_measure'),
    path('api/team/', api.add_team_member, name='api_add_team_member'),
]
