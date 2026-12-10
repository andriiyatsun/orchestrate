# Розгортання

Документ пояснює, як запустити застосунок у робочому середовищі. Локальний запуск для розробки описаний у [README](../README.md#запуск-локально).

**Адреса застосунку:** `https://<домен>`

## Зміст

1. [Що запускається](#1-що-запускається)
2. [Вимоги](#2-вимоги)
3. [Змінні оточення](#3-змінні-оточення)
4. [Запуск](#4-запуск)
5. [Стан, логи, зупинка](#5-стан-логи-зупинка)
6. [Профілі та сповіщення](#6-профілі-та-сповіщення)
7. [Демо на Render](#7-демо-на-render)

## 1. Що запускається

[`docker-compose.yml`](../docker-compose.yml) запускає три сервіси.

```mermaid
flowchart LR
    U[Інтернет] -->|80, 443| G[gateway: Caddy]
    G --> A[app: Orchestrate]
    A --> P[(postgres)]
```

| Сервіс | Роль |
|---|---|
| `gateway` | HTTPS, сертифікат, переадресація з HTTP |
| `app` | застосунок у профілі `prod` |
| `postgres` | PostgreSQL 17 |

Назовні відкриті лише порти 80 і 443. Порт 8080 доступний тільки з самого сервера.

Дані зберігаються в томах: `postgres-data` (база), `batch-data` (файли експорту), `caddy-data` і `caddy-config` (сертифікати).

## 2. Вимоги

- Docker з Docker Compose.
- Домен, який веде на сервер, і відкриті порти 80 та 443. Для локальної перевірки домен `localhost`.
- Ключ Gemini API.
- Адреса webhook для сповіщень.

## 3. Змінні оточення

Скопіюй [`.env.example`](../.env.example) у `.env` і заповни. Файл `.env` не комітиться.

| Змінна | Обов'язкова | Призначення |
|---|:-:|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | так | база даних |
| `ORCHESTRATE_JWT_SECRET` | так | підпис токенів, від 32 байтів: `openssl rand -base64 48` |
| `GEMINI_API_KEY` | так | аналіз фото |
| `ORCHESTRATE_NOTIFICATION_WEBHOOK_URL` | так | куди надсилати сповіщення |
| `ORCHESTRATE_DOMAIN` | так | домен для HTTPS |
| `ORCHESTRATE_SECURITY_CORS_ALLOWED_ORIGINS` | так | дозволені джерела через кому |
| `ORCHESTRATE_ACME_EMAIL` | ні | пошта для Let's Encrypt |
| `ORCHESTRATE_ADMIN_EMAIL`, `ORCHESTRATE_ADMIN_PASSWORD` | ні, але разом | адміністратор, пароль 12–128 символів |

## 4. Запуск

```bash
cp .env.example .env
# edit .env
docker compose up -d --build
docker compose ps
```

Міграції бази застосовуються автоматично під час старту. Застосунок стартує після готовності бази, а gateway після готовності застосунку.

## 5. Стан, логи, зупинка

**Стан.** Docker перевіряє `/actuator/health/readiness`: чи готовий застосунок і чи доступна база.

**Логи.** У `prod` вони пишуться у файли всередині контейнера.

```bash
docker compose exec app tail -n 50 logs/app.log
```

**Зупинка.**

```bash
docker compose stop
```

Після сигналу зупинки застосунок не приймає нових запитів і до 30 секунд завершує поточні.

`docker compose down -v` видаляє томи разом із базою. У робочому середовищі цього не роби.

## 6. Профілі та сповіщення

Один із профілів треба вказати обов'язково.

| | `dev` | `prod` |
|---|---|---|
| База | локальна, значення задані заздалегідь | зі змінних оточення |
| Сповіщення | у лог | на webhook |
| SQL у логах | так | ні |
| Swagger UI | увімкнений | вимкнений |
| Демонстраційні задачі | увімкнені | вимкнені |
| Тестові акаунти | створюються | не створюються |

### Налаштування сповіщень

Усі властивості починаються з `orchestrate.notification.`

| Властивість | Значення |
|---|---|
| `enabled` | `false` вимикає сповіщення |
| `channel` | `log` або `webhook` |
| `source` | назва відправника в сповіщенні |
| `include-details` | чи писати подробиці в лог |
| `webhook.url` | обов'язкова для каналу `webhook` |
| `webhook.timeout` | у `prod` 3 секунди |

Власний канал доставки додається біном, який реалізує `NotificationSender`.

## 7. Демо на Render

Для разового демо без власного сервера: [`render.yaml`](../render.yaml) описує безкоштовні веб-сервіс (збирається з
`Dockerfile`) і PostgreSQL у регіоні Frankfurt. Застосунок працює з профілями `prod,render`;
[`application-render.properties`](../src/main/resources/application-render.properties) складає JDBC-адресу з частин,
які передає Render, обмежує потоки й пул з'єднань під 512 МБ, довіряє `X-Forwarded-*` від балансувальника і бере
CORS-джерело з `RENDER_EXTERNAL_URL`.

1. Render Dashboard → New → Blueprint → репозиторій і гілка з `render.yaml`.
2. Ввести `GEMINI_API_KEY` і `ORCHESTRATE_NOTIFICATION_WEBHOOK_URL`. `ORCHESTRATE_JWT_SECRET` і доступ до бази
   Render задає сам.
3. Перевірити `https://<сервіс>.onrender.com/actuator/health/readiness` → `{"status":"UP"}`.

Обмеження free: сервіс засинає після 15 хв без запитів (перший запит після паузи — близько хвилини), база
видаляється через 30 днів, файли в `batch/` зникають при перезапуску.
