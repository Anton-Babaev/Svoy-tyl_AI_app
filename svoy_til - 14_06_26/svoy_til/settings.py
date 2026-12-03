"""
Django settings for svoy_til project.
"""

import os
import logging
from pathlib import Path
from dotenv import load_dotenv

# Загружаем .env файл (если есть)
env_path = Path(__file__).resolve().parent / '.env'
if env_path.exists():
    load_dotenv(env_path)

# Если есть .env.dev - загружаем его поверх (для локальной разработки)
dev_env_path = Path(__file__).resolve().parent / '.env.dev'
if dev_env_path.exists():
    load_dotenv(dev_env_path, override=True)

# Build paths inside the project like this: BASE_DIR / 'subdir'.
BASE_DIR = Path(__file__).resolve().parent.parent

# SECURITY WARNING: keep the secret key used in production secret!
SECRET_KEY = os.environ['DJANGO_SECRET_KEY']

# SECURITY WARNING: don't run with debug turned on in production!
DEBUG = os.environ.get('DJANGO_DEBUG', 'False').lower() == 'true'

ALLOWED_HOSTS = ['xn----ctbvjmql6e.xn--p1ai', 'www.xn----ctbvjmql6e.xn--p1ai', 'svoy-til.ru','www.svoy-til.ru', '127.0.0.1', 'localhost']

# Sentry для мониторинга ошибок
SENTRY_DSN = os.environ.get('SENTRY_DSN', '')
if SENTRY_DSN:
    import sentry_sdk
    from sentry_sdk.integrations.django import DjangoIntegration
    from sentry_sdk.integrations.logging import LoggingIntegration
    
    sentry_sdk.init(
        dsn=SENTRY_DSN,
        integrations=[
            DjangoIntegration(),
            LoggingIntegration(
                level=logging.INFO,
                event_level=logging.ERROR
            ),
        ],
        environment=os.environ.get('SENTRY_ENVIRONMENT', 'production'),
        traces_sample_rate=0.1,
        send_default_pii=True,
    )

# Application definition
INSTALLED_APPS = [
    'django.contrib.admin',
    'django.contrib.auth',
    'django.contrib.contenttypes',
    'django.contrib.sessions',
    'django.contrib.messages',
    'django.contrib.staticfiles',
    'axes',  # Защита от брутфорса
    'main',
    'accounts',
    'members',
]

MIDDLEWARE = [
    'django.middleware.security.SecurityMiddleware',
    'csp.middleware.CSPMiddleware',  # Content Security Policy
    'django.contrib.sessions.middleware.SessionMiddleware',
    'django.middleware.common.CommonMiddleware',
    'django.middleware.csrf.CsrfViewMiddleware',
    'django.contrib.auth.middleware.AuthenticationMiddleware',
    'axes.middleware.AxesMiddleware',  # Защита от брутфорса (после AuthenticationMiddleware)
    'django.contrib.messages.middleware.MessageMiddleware',
    'django.middleware.clickjacking.XFrameOptionsMiddleware',
]

ROOT_URLCONF = 'svoy_til.urls'

TEMPLATES = [
    {
        'BACKEND': 'django.template.backends.django.DjangoTemplates',
        'DIRS': [BASE_DIR / 'templates'],
        'APP_DIRS': True,
        'OPTIONS': {
            'context_processors': [
                'django.template.context_processors.debug',
                'django.template.context_processors.request',
                'django.contrib.auth.context_processors.auth',
                'django.contrib.messages.context_processors.messages',
            ],
        },
    },
]

WSGI_APPLICATION = 'svoy_til.wsgi.application'

# Database
if os.environ.get('DB_ENGINE', 'mysql') == 'sqlite3':
    DATABASES = {
        'default': {
            'ENGINE': 'django.db.backends.sqlite3',
            'NAME': BASE_DIR / 'db.sqlite3',
            'CONN_MAX_AGE': 60,
        }
    }
else:
    DATABASES = {
        'default': {
            'ENGINE': 'django.db.backends.mysql',
            'NAME': os.environ['DB_NAME'],
            'USER': os.environ['DB_USER'],
            'PASSWORD': os.environ['DB_PASSWORD'],
            'HOST': os.environ.get('DB_HOST', 'localhost'),
            'PORT': os.environ.get('DB_PORT', '3306'),
            'CONN_MAX_AGE': 60,
            'OPTIONS': {
                'charset': 'utf8mb4',
            },
        }
    }

# Cache configuration
CACHES = {
    'default': {
        'BACKEND': 'django.core.cache.backends.locmem.LocMemCache',
        'LOCATION': 'unique-snowflake',
    }
}

# Session engine (cached_db — быстрее, чем чистая БД)
SESSION_ENGINE = 'django.contrib.sessions.backends.cached_db'

# Password validation
AUTH_PASSWORD_VALIDATORS = [
    {'NAME': 'django.contrib.auth.password_validation.UserAttributeSimilarityValidator'},
    {'NAME': 'django.contrib.auth.password_validation.MinimumLengthValidator'},
    {'NAME': 'django.contrib.auth.password_validation.CommonPasswordValidator'},
    {'NAME': 'django.contrib.auth.password_validation.NumericPasswordValidator'},
]

# Internationalization
LANGUAGE_CODE = 'ru-ru'
TIME_ZONE = 'Europe/Moscow'
USE_I18N = True
USE_TZ = True

# Static files (CSS, JavaScript, Images)
STATIC_URL = '/static/'
STATICFILES_DIRS = [BASE_DIR / 'static']
STATIC_ROOT = BASE_DIR / 'staticfiles'

# Media files
MEDIA_URL = '/media/'
MEDIA_ROOT = BASE_DIR / 'media'

# Login/Logout settings
LOGIN_URL = 'accounts:login'
LOGIN_REDIRECT_URL = 'accounts:profile'
LOGOUT_REDIRECT_URL = 'home'

# Email settings
EMAIL_BACKEND_TYPE = os.environ.get('EMAIL_BACKEND_TYPE', 'smtp')
if EMAIL_BACKEND_TYPE == 'smtp':
    EMAIL_BACKEND = 'django.core.mail.backends.smtp.EmailBackend'
elif EMAIL_BACKEND_TYPE == 'console':
    EMAIL_BACKEND = 'django.core.mail.backends.console.EmailBackend'
else:
    EMAIL_BACKEND = EMAIL_BACKEND_TYPE
EMAIL_HOST = os.environ.get('EMAIL_HOST', 'mail.hosting.reg.ru')
EMAIL_PORT = int(os.environ.get('EMAIL_PORT', 465))
EMAIL_USE_SSL = os.environ.get('EMAIL_USE_SSL', 'True').lower() == 'true'
EMAIL_USE_TLS = os.environ.get('EMAIL_USE_TLS', 'False').lower() == 'true'
EMAIL_HOST_USER = os.environ['EMAIL_HOST_USER']
EMAIL_HOST_PASSWORD = os.environ['EMAIL_HOST_PASSWORD']
DEFAULT_FROM_EMAIL = os.environ['DEFAULT_FROM_EMAIL']

# Admin emails for notifications
ADMIN_EMAILS = os.environ.get('ADMIN_EMAILS', 'babaev@xn----ctbvjmql6e.xn--p1ai').split(',') 

# API-ключ для публикации новостей с сервера агента (Фаза 3).
# Должен совпадать с SITE_API_KEY на сервере агента.
SITE_API_KEY = os.environ.get('SITE_API_KEY', '')

# Default primary key field type
DEFAULT_AUTO_FIELD = 'django.db.models.BigAutoField'

# Security settings
SECURE_SSL_REDIRECT = not DEBUG
SESSION_COOKIE_SECURE = True
CSRF_COOKIE_SECURE = True
SECURE_HSTS_SECONDS = 31536000
SECURE_HSTS_INCLUDE_SUBDOMAINS = True
SECURE_HSTS_PRELOAD = True
SECURE_CONTENT_TYPE_NOSNIFF = True
SECURE_BROWSER_XSS_FILTER = True
X_FRAME_OPTIONS = 'DENY'

# Upload settings
DATA_UPLOAD_MAX_MEMORY_SIZE = 5242880  # 5MB
FILE_UPLOAD_MAX_MEMORY_SIZE = 5242880

# Authentication backends (axes + стандартный)
AUTHENTICATION_BACKENDS = [
    'axes.backends.AxesBackend',  # Проверка на блокировку
    'django.contrib.auth.backends.ModelBackend',  # Стандартная аутентификация
]

# Axes settings (защита от брутфорса)
AXES_ENABLED = True
AXES_FAILURE_LIMIT = 5  # Максимум 5 неудачных попыток
AXES_COOLOFF_TIME = 1  # Блокировка на 1 час
AXES_RESET_ON_SUCCESS = True  # Сброс счетчика при успешном входе
AXES_LOCKOUT_PARAMETERS = [["username", "ip_address"]]  # Блокировка по комбинации пользователь+IP
# AXES_ONLY_USER_FAILURES удалён — в axes 8.x по умолчанию False

# Content Security Policy
CSP_DEFAULT_SRC = ("'none'",)  # По умолчанию ничего не разрешаем
CSP_STYLE_SRC = ("'self'", "'unsafe-inline'", 'https://fonts.googleapis.com', 'https://cdn.jsdelivr.net')  # CSS
CSP_SCRIPT_SRC = ("'self'", 'https://cdn.jsdelivr.net')  # JavaScript (inline — только по nonce)
CSP_FONT_SRC = ("'self'", 'https://fonts.gstatic.com')  # Шрифты
CSP_IMG_SRC = ("'self'", 'data:', 'https:')  # Изображения (data: для base64, https: для внешних)
CSP_CONNECT_SRC = ("'self'",)  # AJAX/Fetch запросы
CSP_FRAME_SRC = (  # Разрешаем iframe только для видео
    "'self'",
    'https://vk.com',
    'https://rutube.ru',
)
CSP_MEDIA_SRC = ("'self'",)  # Медиафайлы
CSP_OBJECT_SRC = ("'none'",)  # Запрещаем плагины (Flash, Java)
CSP_BASE_URI = ("'self'",)  # Базовый URI только свой
CSP_FORM_ACTION = ("'self'",)  # Формы только на свой сайт
CSP_FRAME_ANCESTORS = ("'none'",)  # Запрещаем встраивание в iframe на других сайтах
CSP_WORKER_SRC = ("'none'",)  # Запрещаем Web Workers
CSP_MANIFEST_SRC = ("'self'",)  # Манифест PWA
CSP_INCLUDE_NONCE_IN = ['script-src']  # Добавляем nonce для inline-скриптов

# Logging configuration
LOGGING = {
    'version': 1,
    'disable_existing_loggers': False,
    'formatters': {
        'verbose': {
            'format': '{levelname} {asctime} {module} {process:d} {thread:d} {message}',
            'style': '{',
        },
        'simple': {
            'format': '{levelname} {message}',
            'style': '{',
        },
    },
    'handlers': {
        'file': {
            'level': 'ERROR',
            'class': 'logging.FileHandler',
            'filename': BASE_DIR / 'logs' / 'django_error.log',
            'formatter': 'verbose',
        },
        'console': {
            'level': 'INFO',
            'class': 'logging.StreamHandler',
            'formatter': 'simple',
        },
    },
    'loggers': {
        'django': {
            'handlers': ['file', 'console'],
            'level': 'INFO',
            'propagate': True,
        },
        'axes': {
            'handlers': ['file', 'console'],
            'level': 'INFO',
            'propagate': False,
        },
    },
}
