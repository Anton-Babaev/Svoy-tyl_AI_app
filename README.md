# «Свой Тыл» — персональный ИИ-агент

Голосовой персональный ассистент для одного пользователя. Принимает команды
голосом, ведёт личный календарь, готовит и публикует новости на сайте ассоциации
и в соцсетях, делает шифрованные резервные копии контактов.

Проект состоит из трёх независимых компонентов, связанных по HTTPS:

```
agent-app (Android, Kotlin/Compose)
      │  HTTPS + Bearer-токен устройства
      ▼
agent-server (FastAPI, VPS)  ── DeepSeek (LLM tool-use)
      │  HTTPS + Bearer SITE_API_KEY  (публикация контента по контракту)
      ▼
svoy_til (Django, общий хостинг) ── сайт «Свой тыл»
```

---

## Возможности (фичи)

### 1. Контент-пайплайн (голос → публикация)

1. Пользователь диктует голосом в Android-клиенте. STT выполняется на устройстве
   (`RecognizerIntent`, с предпочтением офлайн) — на сервер уходит **только текст**.
2. Backend передаёт текст в DeepSeek (OpenAI-совместимый tool-use). Модель готовит
   черновик новости: заголовок + короткий текст для соцсетей + полный текст +
   опционально ссылка / видео-ссылка.
3. Черновик возвращается в клиент на утверждение (**approve / edit / reject**).
   Есть ручная форма создания (без ИИ) как fallback.
4. После утверждения новость публикуется:
   - на сайте (Django API, multipart с обложкой и галереей);
   - во ВКонтакте (`wall.post` + загрузка фото);
   - Telegram (код есть, заблокирован в РФ);
   - Rutube / Дзен / ОК — заглушки/черновики (ограничения платформ).
5. Ручное создание ещё 4 типов контента по контракту: **мероприятия**, **проекты**,
   **меры поддержки**, **люди структуры** (черновики → согласование → публикация).
6. RSS-дайджест (cron): сбор статей из лент → DeepSeek → черновик новости.

### 2. Планировщик (личный календарь)

1. Два Android-виджета (Jetpack Glance):
   - **календарь** — личный календарь из БД backend (НЕ Google Calendar), переключение
     месяцев, точки событий, кнопка «+»;
   - **список ближайших дел** — ближайшие события из БД.
2. Календарь хранится в БД backend (модель `CalendarEvent`):
   `kind = reminder | event | task | birthday`, `recurring = none | yearly`,
   `notified`, `remind_minutes_before`.
3. Публичные мероприятия сайта подтягиваются **read-only** через `GET /api/events/list/`
   и показываются отдельным слоем.
4. Создание событий/задач/дней рождения — голосом (LLM tool-use) и через ручные формы.
5. Напоминания: клиент опрашивает `GET /calendar/due` через WorkManager, показывает
   локальные уведомления и подтверждает доставку (`POST /calendar/due/ack`).
6. Шифрованный (Fernet) бэкап контактов на сервере.

### Безопасность (реализовано)

- Bearer-токен устройства (в БД хранится SHA-256 хэш `Device.token_hash`), в Android —
  `EncryptedSharedPreferences` (Keystore).
- Шифрование токенов соцсетей и контактов — Fernet.
- Rate-limit на `/auth/register` и `/agent/command`; pydantic-валидация аргументов
  LLM-инструментов (защита от prompt injection).
- Валидация загрузки изображений (размер + сигнатура + безопасное имя).
- Атомарный `approve → publish` (optimistic lock) + статусы `partial`/`failed` + retry.
- Аудит-лог (`app.audit`) для approve/publish и деструктивных операций.
- Сайт: CSP без `unsafe-inline`, автоэскейп контента, санитизация rutube-iframe,
  django-axes/ratelimit/csp, HSTS.

---

## Стек

| Компонент | Технологии |
|---|---|
| agent-server | Python 3.12, FastAPI, SQLAlchemy 2.0 (sync), Alembic, SQLite, httpx, pydantic-settings, cryptography (Fernet) |
| LLM | DeepSeek (OpenAI-совместимый Chat Completions + tool-use) |
| svoy_til (сайт) | Python 3.10, Django 4.2.30, MySQL, Passenger, django-axes + django-csp + django-ratelimit, bleach |
| agent-app | Kotlin, Jetpack Compose (Material 3), Retrofit + Gson, OkHttp (кастомный DNS), WorkManager, Jetpack Glance, Coil |

## Структура репозитория

```
agent-server/          # FastAPI-бэкенд (агент)
  app/
    routers/           # транспорт (HTTP-эндпоинты)
    services/          # домен + инфраструктура
      agent.py         # оркестратор голосовой команды
      tools.py         # исполнители LLM-инструментов + диспетчер
      llm.py           # DeepSeek-клиент + описания инструментов
      tool_schemas.py  # pydantic-валидация аргументов инструментов
      news.py, site_publish.py, digest.py
      social/          # коннекторы vk/telegram/site/rutube/dzen/ok
      storage.py, http.py
    models.py, schemas.py, config.py, database.py, deps.py, security.py, rate_limit.py
    alembic/versions/
    tests/
agent-app/             # Android-приложение
  app/src/main/java/ru/svoytil/agent/
    data/  ui/  widget/  worker/  util/
svoy_til - 14_06_26/   # Django-сайт «Свой тыл»
  main/  accounts/  members/  svoy_til/  templates/  static/
docs/                  # контракт «агент ↔ сайт»
```

---

## Инструкции

### 1. Backend (agent-server)

```bash
cd agent-server
python -m venv .venv && .\.venv\Scripts\activate      # Windows
pip install -r requirements.txt
copy .env.example .env                                 # заполните ключи
uvicorn app.main:app --reload                          # http://127.0.0.1:8000/docs
```

Тесты: `python -m pytest -q`.

Продакшен-развёртывание: см. `agent-server/deploy/README.md` (nginx + systemd unit `agent`).
Миграции БД: `alembic upgrade head`. Периодика: `python -m app.cli digest` (cron).

Ключи в `.env`: `DEEPSEEK_API_KEY`, `FERNET_KEY`, `REGISTRATION_CODE`, `SITE_API_URL`,
`SITE_API_KEY`, `SECRET_KEY`. Токены соцсетей хранятся в БД зашифрованно (Fernet).

### 2. Сайт (svoy_til)

```bash
cd "svoy_til - 14_06_26"
python -m venv .sitecheck-venv && .\.sitecheck-venv\Scripts\activate
pip install -r requirements.txt
# в svoy_til/.env: DJANGO_SECRET_KEY, DB_*, SITE_API_KEY
python manage.py migrate
python manage.py check
```

Публикация с агента: `Authorization: Bearer <SITE_API_KEY>` на
`/api/news/publish/`, `/api/events/`, `/api/projects/`, `/api/support-measures/`, `/api/team/`.
Публичный список мероприятий (для календаря): `GET /api/events/list/`.

Развёртывание на shared-хостинге Reg.ru — по FTP, перезапуск Passenger через файл `.restart-app`.

### 3. Android (agent-app)

Открыть в Android Studio → `API_BASE_URL` задаётся в `app/build.gradle.kts`
(`https://agent.svoy-til.ru`) → Build APK.

Сборка из командной строки:
```bash
cd agent-app
gradle.bat assembleDebug
```

Подробнее: `agent-app/README.md`.

### Проверка безопасности зависимостей

```bash
pip install pip-audit && pip-audit -r agent-server/requirements.txt
pip-audit -r "svoy_til - 14_06_26/requirements.txt"
bandit -r agent-server/app
```

---

## Секреты и ключи

| Ключ | Где хранится |
|---|---|
| DeepSeek API-ключ | `agent-server/.env` |
| `FERNET_KEY` (шифрование) | `agent-server/.env` |
| `REGISTRATION_CODE` | `agent-server/.env` |
| VK / Telegram / Rutube / Дзен / ОК токены | БД сервера (зашифрованы Fernet) |
| `SITE_API_KEY` (агент ↔ сайт) | `.env` сервера и `.env` сайта (одинаковый) |

> Секреты, ключи и резервные коды **не коммитятся** (см. `.gitignore`) и хранятся
> только в `.env` на сервере / в защищённом хранилище устройства.
