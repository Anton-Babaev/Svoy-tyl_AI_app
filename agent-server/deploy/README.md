# Развёртывание на VPS (Reg.ru / Ubuntu 24.04)

Пошаговая инструкция для переноса сервера приложения в продакшен.

## 0. Что нужно заранее

- VPS с Ubuntu 24.04 (хватит 1–2 vCPU / 2 ГБ RAM / 20–40 ГБ SSD).
- Домен/поддомен, указывающий на IP сервера (например `agent.svoy-til.ru`).
- Заполненный `.env` (DeepSeek, FERNET_KEY, REGISTRATION_CODE, DB_PASSWORD).

## 1. Базовая настройка сервера (безопасность)

```bash
# Обновление
sudo apt update && sudo apt upgrade -y
sudo apt install -y ufw fail2ban unattended-upgrades

# Файрвол: открыть только SSH, HTTP, HTTPS
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable

# SSH только по ключу: в /etc/ssh/sshd_config убедитесь
# PasswordAuthentication no  (после того, как ключ уже добавлен)

# Автообновления ОС
sudo dpkg-reconfigure -plow unattended-upgrades
```

## 2. Вариант А — Docker (рекомендуется)

```bash
sudo apt install -y docker.io docker-compose-v2

# Кладём проект в /opt/agent-server, там же .env
# (НЕ коммитьте .env; скопируйте его на сервер отдельно, напр. по scp)

cd /opt/agent-server
# Добавить DB_PASSWORD в .env (пароль PostgreSQL)
docker compose up -d --build

# Применить миграции (первый запуск):
docker compose exec app alembic upgrade head
```

Проверка: `curl http://127.0.0.1:8000/health` → `{"status":"ok"}`.

## 3. Вариант Б — systemd (без Docker)

```bash
sudo apt install -y python3.12-venv postgresql
sudo -u postgres createuser agent --pwprompt
sudo -u postgres createdb -O agent agent

# Создаём пользователя и венв
sudo useradd -r -m -d /opt/agent-server agent
cd /opt/agent-server
sudo -u agent python3 -m venv .venv
sudo -u agent .venv/bin/pip install -r requirements.txt

# systemd-юнит из deploy/agent.service
sudo cp deploy/agent.service /etc/systemd/system/agent.service
sudo systemctl daemon-reload
sudo systemctl enable --now agent
```

## 4. nginx + TLS (Let's Encrypt)

```bash
sudo apt install -y nginx certbot python3-certbot-nginx

# Скопировать deploy/nginx.conf, заменив домен:
sudo cp deploy/nginx.conf /etc/nginx/sites-available/agent
sudo ln -s /etc/nginx/sites-available/agent /etc/nginx/sites-enabled/agent

# Выпустить сертификат:
sudo certbot --nginx -d agent.svoy-til.ru

sudo systemctl reload nginx
```

## 5. Периодические задачи (cron)

Дайджест новостей — 2 раза в неделю (например пн и чт в 08:00):

```bash
sudo crontab -e
# Вариант Docker:
0 8 * * 1,4 cd /opt/agent-server && docker compose exec -T app python -m app.cli digest >> /var/log/agent-digest.log 2>&1
# Вариант systemd:
0 8 * * 1,4 cd /opt/agent-server && .venv/bin/python -m app.cli digest >> /var/log/agent-digest.log 2>&1
```

## 6. Бэкап данных сервера

```bash
# Дамп БД + шифрованные бэкапы контактов (папка ./backups) — на внешнее хранилище.
# Пример ежедневного дампа (cron):
0 3 * * * docker compose exec -T db pg_dump -U agent agent | gzip > /var/backups/agent_$(date +\%F).sql.gz
```

## 7. Проверка после деплоя

- `https://agent.svoy-til.ru/health` → `{"status":"ok"}`.
- Регистрация устройства по `REGISTRATION_CODE` через `/docs`.
- Публикация тестовой новости в VK (через `/news` + `/social/accounts`).
