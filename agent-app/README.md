# Android-приложение «Тыл» (Фаза 2)

Нативное Android-приложение (Kotlin + Jetpack Compose) — голосовой интерфейс
к серверу агента. Собирается в APK без публикации в Google Play.

## Что реализовано

- **Регистрация устройства** — первый запуск: имя + код регистрации → получение токена.
- **Голосовая команда** — распознавание речи (RecognizerIntent) + отправка на `/agent/command`, вывод ответа.
- **Календарь** — вкладка с ближайшими событиями + **виджет на рабочий стол** (`CalendarWidgetProvider`).
- **Согласование новостей** — вкладка «Новости»: предпросмотр → «Опубликовать»/«Отклонить».
- **Бэкап контактов** — `ContactsBackupWorker` (раз в сутки, WorkManager) читает телефонную книгу и шлёт на сервер.
- **Напоминания** — `ReminderWorker` (раз в 15 мин) опрашивает `/calendar/due` и показывает уведомления.
- **Сетевой слой** — Retrofit + Gson, автозаголовок `Authorization: Bearer <token>`.
- **Разрешения** — запрашиваются при запуске (микрофон, контакты, уведомления).

## Структура

```
app/src/main/java/ru/svoytil/agent/
├── App.kt                     # Application: TokenStore, ApiClient, воркеры, канал уведомлений
├── MainActivity.kt            # навигация: Голос / Календарь / Новости
├── data/
│   ├── Api.kt                 # Retrofit-интерфейс + DTO (соответствуют бэкенду)
│   ├── ApiClient.kt           # синглтон Retrofit + auth-interceptor
│   ├── TokenStore.kt          # хранение токена (TODO: Keystore)
│   └── ContactsRepository.kt  # чтение контактов (ContentResolver)
├── ui/
│   ├── VoiceScreen.kt
│   ├── CalendarScreen.kt
│   └── NewsScreen.kt
├── worker/
│   ├── ContactsBackupWorker.kt
│   └── ReminderWorker.kt
└── widget/
    └── CalendarWidgetProvider.kt
```

## Сборка

1. Откройте папку `agent-app` в **Android Studio** (JDK 17, Android SDK 35).
2. Укажите адрес сервера в `app/build.gradle.kts` → `buildConfigField("API_BASE_URL", ...)`.
3. **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Установите APK (разрешить установку из неизвестных источников).

## TODO / что доделать

- **Хранение токена** — перевести с SharedPreferences на Android Keystore/EncryptedSharedPreferences.
- **Виджет** — сейчас показывает простой список; можно перевести на Glance (Compose) и добавить кнопку «+».
- **Создание напоминания вручную** — через голос уже работает; можно добавить форму в календаре.
- **Прокси для Telegram** — публикация в Telegram с сервера в РФ требует прокси (или отложить).

## Требования к устройству

- Android 8.0+ (minSdk 26).
- Разрешения: интернет, микрофон, контакты, уведомления.

## Обмен с сервером

```
[Микрофон] → SpeechRecognizer (на телефоне) → текст
     → POST /agent/command {transcript}  →  сервер (DeepSeek → действие)
     ← {reply, actions}  ←  ответ агента
```

Секреты (DeepSeek/VK/Telegram) на телефоне не хранятся — только токен устройства.
