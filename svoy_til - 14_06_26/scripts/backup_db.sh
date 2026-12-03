#!/bin/bash
# Скрипт бэкапа базы данных MySQL для проекта "Свой Тыл"
# Запускать через cron: 0 3 * * * /path/to/scripts/backup_db.sh

# Конфигурация
BACKUP_DIR="/var/backups/svoy_til/db"
DB_NAME="${DB_NAME:-svoy_til}"
DB_USER="${DB_USER:-svoy_til_user}"
DB_PASSWORD="${DB_PASSWORD}"
DB_HOST="${DB_HOST:-localhost}"
RETENTION_DAYS=30
DATE=$(date +%Y%m%d_%H%M%S)
BACKUP_FILE="${BACKUP_DIR}/${DB_NAME}_${DATE}.sql.gz"

# Создаем директорию для бэкапов
mkdir -p "$BACKUP_DIR"

# Выполняем дамп базы данных
mysqldump \
    --user="$DB_USER" \
    --password="$DB_PASSWORD" \
    --host="$DB_HOST" \
    --single-transaction \
    --routines \
    --triggers \
    --events \
    "$DB_NAME" | gzip > "$BACKUP_FILE"

# Проверяем успешность
if [ $? -eq 0 ]; then
    echo "Бэкап успешно создан: $BACKUP_FILE"
    
    # Удаляем старые бэкапы (старше RETENTION_DAYS дней)
    find "$BACKUP_DIR" -name "${DB_NAME}_*.sql.gz" -mtime +$RETENTION_DAYS -delete
    
    # Отправляем уведомление (опционально)
    # curl -s -X POST "https://api.telegram.org/bot${TELEGRAM_BOT_TOKEN}/sendMessage" \
    #     -d "chat_id=${TELEGRAM_CHAT_ID}" \
    #     -d "text=✅ Бэкап БД ${DB_NAME} создан: ${BACKUP_FILE}"
else
    echo "ОШИБКА: Не удалось создать бэкап"
    exit 1
fi