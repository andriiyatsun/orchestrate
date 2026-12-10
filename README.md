# Orchestrate

Orchestrate розподіляє побутові обов'язки між мешканцями спільної домівки. Застосунок веде чергу і показує, хто виконує обов'язок зараз.

## Зміст

- [Можливості](#можливості)
- [Технології](#технології)
- [Запуск локально](#запуск-локально)
- [Документація](#документація)

## Можливості

- Реєстрація, вхід, профіль і видалення акаунта.
- Домівки: створення, коди запрошення, права учасників, передача власності.
- Обов'язки: створення, імпорт із CSV, група виконавців, черга.
- Відмітка виконання, за потреби з підтвердженням іншим учасником.
- Обмін чергою: постійний або на один цикл.
- Статистика виконань за період.
- Аналіз фото кімнати моделлю Gemini.
- Сповіщення, журнал аудиту, метрики.

Користуватися застосунком можна через вебінтерфейс або REST API.

## Технології

| Частина | Що використано |
|---|---|
| Мова і збірка | Java 25, Gradle |
| Застосунок | Spring Boot, Spring Modulith (модульний моноліт) |
| Вебінтерфейс | Thymeleaf |
| База даних | PostgreSQL 17, Spring Data JPA, Flyway |
| Безпека | Spring Security, JWT, Argon2id |
| Фонові задачі | Spring Scheduling, ShedLock, Spring Batch |
| Інше | Caffeine, Spring AI (Gemini), springdoc, Actuator |
| Тести | JUnit, Mockito, Testcontainers, Playwright, JaCoCo |

## Запуск локально

Потрібні JDK 25 і Docker.

1. Запусти базу:
   ```bash
   docker compose -f docker-compose.dev.yml up -d
   ```
2. Запусти застосунок. Профіль обов'язковий, без нього застосунок не стартує.
   ```bash
   ./gradlew bootRun --args='--spring.profiles.active=dev'
   ```
3. Відкрий:
    - вебінтерфейс: <http://localhost:8080/login>
    - Swagger UI: <http://localhost:8080/swagger-ui/index.html>

Для аналізу фото задай змінну `GEMINI_API_KEY`. Без неї решта застосунку працює, а аналіз повертає резервний результат.

### Тестові акаунти профілю `dev`

| Email | Пароль | Хто це |
|---|---|---|
| `dev.owner@orchestrate.test` | `dev-password-123` | користувач для ролі власника домівки |
| `dev.resident@orchestrate.test` | `dev-password-123` | звичайний користувач |
| `dev.admin@orchestrate.test` | `dev-password-123` | адміністратор системи |
| `admin@orchestrate.test` | `admin-password-123` | адміністратор системи |

### Демо-дім з історією

У профілі `dev` під час першого запуску створюється дім «Велика квартира (демо)»: 8 мешканців, 12 обов’язків
різної складності, історія виконань за пів року (з відхиленнями й коментарями), виконання на підтвердженні
та пропозиції обов’язків. Пароль усіх демо-акаунтів — `Demo-pass-2026!` (змінюється властивістю
`orchestrate.demo-seed.password`).

| Email | Хто це в демо-домі |
|---|---|
| `demo.olena@orchestrate.test` | Олена Коваль — власниця, усі права |
| `demo.andrii@orchestrate.test` | Андрій Мельник — керує обов’язками й підтверджує виконання |
| `demo.iryna@orchestrate.test` | Ірина Шевчук — підтверджує виконання |
| `demo.taras@orchestrate.test` | Тарас Бондаренко — мешканець без прав, автор пропозиції |
| `demo.mariia@orchestrate.test` | Марія Ткаченко — може запрошувати |
| `demo.bohdan@orchestrate.test` | Богдан Кравчук — мешканець |
| `demo.sofiia@orchestrate.test` | Софія Олійник — мешканка, авторка пропозиції |
| `demo.dmytro@orchestrate.test` | Дмитро Лисенко — мешканець |

Скинути локальну базу разом із даними: `docker compose -f docker-compose.dev.yml down -v`.

## Документація

### Основне

| Документ | Про що |
|---|---|
| [Бізнес-логіка](docs/business-logic.md) | сценарії, права, обмеження |
| [Архітектура](docs/architecture.md) | модулі та їхня взаємодія |
| [REST API](docs/api.md) | ендпоінти та помилки |

### За темами

| Тема | Документ |
|---|---|
| Бази даних, Spring Data JPA | [База даних](docs/database/db.md) |
| Схема таблиць | [Опис таблиць](docs/database/schema/README.md) |
| Логування (SLF4J, MDC) | [Логування](docs/logging.md) |
| OpenAPI, Swagger UI | [REST API](docs/api.md#7-swagger-і-postman) |
| Spring Security | [Безпека](docs/security.md) |
| Інтеграційне тестування | [Тестування](docs/testing.md) |
| Web і шаблонізація | [Вебінтерфейс](docs/web.md) |
| Розгортання | [Розгортання](docs/deployment.md) |
| Spring Actuator | [Моніторинг](docs/monitoring.md) |
| Аспекти (AOP) | [Аспект аудиту](docs/architecture.md#8-аспект-аудиту-aop) |
| Scheduler і Cache | [Фонові задачі та кеш](docs/background.md) |
| Spring AI | [Аналіз фото](docs/ai.md) |
| Spring Batch | [Пакетна обробка](docs/background.md#3-spring-batch) |