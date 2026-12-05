"""Точка входа FastAPI-приложения."""

from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from .config import get_settings
from .database import Base, engine
from .routers import agent, app_meta, assistant, auth, calendar, contacts, content, documents, features, health, news, people, search, social, speech


@asynccontextmanager
async def lifespan(app: FastAPI):
    # В разработке создаём таблицы на лету; в проде схему ведут Alembic-миграции.
    if not get_settings().is_production:
        Base.metadata.create_all(bind=engine)
    yield


def create_app() -> FastAPI:
    settings = get_settings()

    app = FastAPI(
        title=settings.APP_NAME,
        version="0.1.0",
        lifespan=lifespan,
    )

    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.CORS_ORIGINS,
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    app.include_router(health.router)
    app.include_router(agent.router)
    app.include_router(auth.router)
    app.include_router(calendar.router)
    app.include_router(contacts.router)
    app.include_router(people.router)
    app.include_router(search.router)
    app.include_router(news.router)
    app.include_router(content.router)
    app.include_router(social.router)
    app.include_router(app_meta.router)
    app.include_router(speech.router)
    app.include_router(assistant.router)
    app.include_router(documents.router)
    app.include_router(features.router)

    # Раздача загруженных изображений новостей (для отображения в приложении)
    upload_dir = Path(settings.NEWS_IMAGES_DIR).resolve()
    upload_dir.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads/news", StaticFiles(directory=str(upload_dir)), name="news-uploads")

    # Раздача APK для автообновления
    apk_dir = Path(settings.APK_DIR).resolve()
    apk_dir.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads/apk", StaticFiles(directory=str(apk_dir)), name="apk-uploads")

    # Раздача фото контактов (личная CRM)
    contacts_dir = Path(settings.CONTACTS_PHOTOS_DIR).resolve()
    contacts_dir.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads/contacts", StaticFiles(directory=str(contacts_dir)), name="contacts-photos")

    # Раздача модели Vosk (офлайн wake-word)
    models_dir = Path(settings.MODELS_DIR).resolve()
    models_dir.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads/models", StaticFiles(directory=str(models_dir)), name="models")

    return app


app = create_app()
