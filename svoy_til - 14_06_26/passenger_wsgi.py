# -*- coding: utf-8 -*-
import os, sys
from pathlib import Path

# Путь к корню сайта (родительская папка для svoy_til)
project_root = '/var/www/u3512494/data/www/xn----ctbvjmql6e.xn--p1ai'
sys.path.insert(0, project_root)

# Путь к site-packages вашего виртуального окружения
sys.path.insert(1, '/var/www/u3512494/data/djangoenv/lib/python3.10/site-packages')

# Загружаем переменные окружения из .env файла
from dotenv import load_dotenv
env_path = Path(project_root) / 'svoy_til' / '.env'
if env_path.exists():
    load_dotenv(env_path)

os.environ['DJANGO_SETTINGS_MODULE'] = 'svoy_til.settings'

from django.core.wsgi import get_wsgi_application
application = get_wsgi_application()