# Тестування

Документ пояснює, які є тести і як їх запускати.

## Зміст

1. [Види тестів](#1-види-тестів)
2. [Що потрібно](#2-що-потрібно)
3. [Команди](#3-команди)
4. [Покриття](#4-покриття)
5. [Де лежать тести](#5-де-лежать-тести)
6. [Перевірки в CI](#6-перевірки-в-ci)

## 1. Види тестів

| Вид | Що перевіряє | Позначка |
|---|---|---|
| Юніт | окремий клас або контролер, без повного застосунку | без позначки |
| Інтеграційні | застосунок зі справжнім PostgreSQL | `@IntegrationTest` |
| Наскрізні (E2E) | сценарії користувача у браузері | `@E2ETest` |

### Тести контролерів і сервісів

| Що | Приклади класів | Як перевіряється |
|---|---|---|
| контролери окремо | `ChoreControllerTest`, `SwapRequestControllerTest` | `@WebMvcTest`, сервіс замінений макетом |
| сервіси окремо | `HouseholdServiceImplTest`, `RotationServiceImplTest` | Mockito |
| API разом із сервісами й базою | `HouseholdApiIntegrationTest`, `ChoreApiIntegrationTest`, `SwapRequestApiIntegrationTest`, `UserApiIntegrationTest` | HTTP-запити до застосунку з PostgreSQL |
| правила між модулями | `HouseholdRulesIntegrationTest`, `SwapRulesIntegrationTest` | сервіси з реальною базою |

## 2. Що потрібно

| Вид | JDK 25 | Docker | Браузер Playwright |
|---|:-:|:-:|:-:|
| Юніт | так | ні | ні |
| Інтеграційні | так | так | ні |
| E2E | так | так | так |

Браузер встановлюється один раз: `./gradlew installPlaywright`.

## 3. Команди

| Команда | Що запускає |
|---|---|
| `./gradlew unitTest` | юніт-тести |
| `./gradlew integrationTest` | інтеграційні |
| `./gradlew e2eTest` | E2E |
| `./gradlew test` | усі тести застосунку |
| `./gradlew :orchestrate-notification-starter:test` | тести стартера сповіщень |

## 4. Покриття

```bash
./gradlew test jacocoTestReport
./gradlew jacocoTestCoverageVerification
```

Звіт: `build/reports/jacoco/test/html/index.html`.

Мінімум: 80% рядків і 70% гілок на рівні всього застосунку, перевіряє `jacocoTestCoverageVerification`.
Пороги не входять у `check` і в CI: покриття збирається окремим викликом.
Звіт не враховує DTO, JPA-сутності, форми й view-об'єкти веб-шару, конфігураційні класи,
згенеровані мапери MapStruct і головний клас застосунку.

Спільний звіт для застосунку і стартера: `./gradlew jacocoAggregatedReport`.

## 5. Де лежать тести

Усі шляхи від `src/test/java/genius/project/orchestrate/`.

| Папка | Що там |
|---|---|
| папки з назвами модулів | тести модулів |
| `integration/` | сценарії через кілька модулів і перевірки міграцій |
| `e2e/` | браузерні тести та об'єкти сторінок |
| `support/` | спільні анотації й допоміжні класи |
| `ModularityTests.java` | межі модулів |

Тести стартера лежать у `orchestrate-notification-starter/src/test`.

## 6. Перевірки в CI

[`ci.yml`](../.github/workflows/ci.yml) виконує по порядку:

1. перевірку `.env.example`;
2. встановлення браузера;
3. `./gradlew check` — усі тести застосунку й стартера;
4. `./gradlew jacocoTestReport` — звіт будується навіть після падіння тестів;
5. `./gradlew jacocoTestCoverageVerification` — пороги перевіряються лише тоді, коли тести пройшли;
6. вивантаження звітів тестів і звіту покриття як артефактів.
