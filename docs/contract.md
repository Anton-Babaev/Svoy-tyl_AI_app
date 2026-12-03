# Контракт «Сервер агента ↔ Сайт»

Цель — гарантировать, что данные, отправляемые агентом на сайт, корректно загружаются
и отображаются. Контракт задаёт точный набор полей каждого типа контента и их маппинг
на модель сайта (Django). Обязательные поля — те, без которых сайт не сможет корректно
отобразить контент.

Все поля, помеченные «обязательное», агент обязан получить (из команды пользователя
или спросить). Необязательные — заполняются, если пользователь их дал.

---

## 1. Новости (News)

| Поле контракта | Тип | Обязат. | → модель сайта |
|---|---|---|---|
| title | строка (≤200) | да | `News.title` |
| content | строка (HTML) | да | `News.content` |
| cover_image | файл-изображение | нет | `News.image` (обложка) |
| images | список файлов (до 4) | нет | `ContentImage` (галерея) |
| vk_video_url | URL | нет | `News.vk_video_url` |
| rutube_iframe | HTML iframe | нет | `News.rutube_iframe` |

Примечание: `short_text` и `link` — поля сервера агента, на сайт не передаются
(`link` при необходимости вставляется внутрь `content`).

## 2. Мероприятия (Event)

| Поле | Тип | Обязат. | → сайт |
|---|---|---|---|
| title | строка (≤200) | да | `Event.title` |
| description | строка | да | `Event.description` |
| short_description | строка (≤500) | да | `Event.short_description` |
| start_date | дата+время | да | `Event.start_date` |
| end_date | дата+время | да | `Event.end_date` |
| registration_deadline | дата+время | нет | `Event.registration_deadline` |
| location | строка (≤255) | да | `Event.location` |
| address | строка (≤500) | нет | `Event.address` |
| max_participants | число ≥0 | нет (0) | `Event.max_participants` |
| image | файл | нет | `Event.image` |
| rutube_iframe | HTML | нет | `Event.rutube_iframe` |
| images | список файлов | нет | `ContentImage` (галерея) |

## 3. Проекты (Project)

| Поле | Тип | Обязат. | → сайт |
|---|---|---|---|
| title | строка (≤200) | да | `Project.title` |
| description | строка | да | `Project.description` |
| start_date | дата | да | `Project.start_date` |
| end_date | дата | нет | `Project.end_date` |
| is_active | bool | нет (true) | `Project.is_active` |
| image | файл | нет | `Project.image` |
| images | список файлов | нет | `ContentImage` (галерея) |

## 4. Меры поддержки (SupportMeasure)

| Поле | Тип | Обязат. | → сайт |
|---|---|---|---|
| title | строка (≤200) | да | `SupportMeasure.title` |
| description | строка | да | `SupportMeasure.description` |
| image | файл | нет | `SupportMeasure.image` |
| document | файл (PDF) | нет | `SupportMeasure.document` |
| images | список файлов | нет | `ContentImage` (галерея) |

## 5. Структура ассоциации (TeamMember)

| Поле | Тип | Обязат. | → сайт |
|---|---|---|---|
| member_type | `employee` \| `partner` | нет (employee) | `TeamMember.member_type` |
| full_name | строка (≤255) | да | `TeamMember.full_name` |
| position | строка (≤255) | да | `TeamMember.position` |
| description | строка | нет | `TeamMember.description` |
| photo | файл | нет | `TeamMember.photo` |
| website | URL | нет | `TeamMember.website` |
| order | число ≥0 | нет (0) | `TeamMember.order` |

---

## API сайта

Каждому типу — свой эндпоинт (единый стиль):

- `POST /api/news/` — создать новость
- `POST /api/events/` — создать мероприятие
- `POST /api/projects/` — создать проект
- `POST /api/support-measures/` — создать меру поддержки
- `POST /api/team/` — добавить человека в структуру

Все эндпоинты принимают JSON (текст) + multipart (файлы: обложка/фото/документ),
проверяют обязательные поля, санитизируют HTML и валидируют число/тип файлов.
Авторизация — `Authorization: Bearer <SITE_API_KEY>`.
