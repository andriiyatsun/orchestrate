# REST API

Документ перелічує всі ендпоінти та помилки. Точні поля запитів і відповідей з прикладами є в Swagger UI.

## Зміст

1. [Базова адреса](#1-базова-адреса)
2. [Отримання токена](#2-отримання-токена)
3. [Спільні правила](#3-спільні-правила)
4. [Ендпоінти](#4-ендпоінти)
5. [Обмеження полів](#5-обмеження-полів)
6. [Помилки](#6-помилки)
7. [Swagger і Postman](#7-swagger-і-postman)

## 1. Базова адреса

Локально: `http://localhost:8080/api/v1`. Усі шляхи нижче починаються після `/api/v1`.

## 2. Отримання токена

1. Зареєструйся: `POST /users` з полями `displayName`, `email`, `password`.
2. Увійди: `POST /auth/login` з полями `username` (це email) і `password`.
3. Передавай `accessToken` у кожному запиті: `Authorization: Bearer <accessToken>`.

Access-токен діє 5 хвилин. Нову пару токенів видає `POST /auth/refresh`. Деталі в [безпеці](security.md#2-вхід-і-токени).

## 3. Спільні правила

- Тіло запиту й відповіді: JSON. Фото та CSV надсилаються як `multipart/form-data` в полі `file`, до 5 МБ.
- Невідоме поле в JSON дає помилку `400`.
- Час передається у форматі ISO-8601, наприклад `2026-09-01T00:00:00Z`.
- Кожна відповідь має заголовок `X-Trace-Id`. За ним запит можна знайти в логах.

## 4. Ендпоінти

Позначення: «учасник» означає учасника цієї домівки, `ADMIN` означає адміністратора системи, назва великими літерами означає право в домівці.

### Вхід

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST /auth/login` | усі | увійти |
| `POST /auth/refresh` | усі, з refresh-токеном | оновити токени |
| `POST /auth/logout` | усі, з refresh-токеном | відкликати refresh-токен |

### Користувачі

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST /users` | усі | зареєструватися |
| `GET /users/me` | увійшов | мій профіль |
| `GET /users` | `ADMIN` | список користувачів |
| `GET /users/{userId}` | сам або `ADMIN` | один користувач |
| `PUT /users/{userId}` | сам або `ADMIN` | змінити ім'я та email |
| `POST /users/{userId}/password` | лише сам | змінити пароль |
| `DELETE /users/{userId}` | сам або `ADMIN` | видалити акаунт |
| `GET /users/{userId}/households` | сам або `ADMIN` | домівки користувача |

### Домівки та учасники

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST /households` | увійшов | створити |
| `GET /households/{householdId}` | учасник | переглянути |
| `PUT /households/{householdId}` | власник | перейменувати |
| `DELETE /households/{householdId}` | власник | видалити |
| `POST /households/{householdId}/ownership-transfer` | власник | передати власність |
| `GET /households/{householdId}/members` | учасник | список учасників |
| `GET /households/{householdId}/members/{userId}` | учасник | один учасник |
| `DELETE /households/{householdId}/members/{userId}` | сам або `MANAGE_MEMBERS` | вийти або видалити учасника |
| `PUT /households/{householdId}/members/{userId}/permissions` | `MANAGE_MEMBERS` | замінити права |
| `GET /households/{householdId}/members/permissions` | `MANAGE_MEMBERS` | права всіх учасників |

Власник, який виходить з домівки з іншими учасниками, передає власність або додає `?deleteHousehold=true`.

### Запрошення

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST /households/{householdId}/invitation-code` | `INVITE_MEMBERS` | створити код |
| `GET /households/{householdId}/invitation-code` | `INVITE_MEMBERS` | чинний код |
| `DELETE /households/{householdId}/invitation-code` | `INVITE_MEMBERS` | відкликати код |
| `POST /households/join` | увійшов | приєднатися за кодом |

### Обов'язки

Далі `{h}` означає `/households/{householdId}`, а `{c}` означає `/households/{householdId}/chores/{choreId}`.

| Метод і шлях | Хто | Дія |
|---|---|---|
| `GET {h}/chores` | учасник | список |
| `GET {c}` | учасник | один обов'язок |
| `POST {h}/chores` | `MANAGE_CHORES` | створити |
| `PUT {c}` | `MANAGE_CHORES` | змінити |
| `DELETE {c}` | `MANAGE_CHORES` | видалити |
| `POST {h}/chores/imports` | `MANAGE_CHORES` | імпортувати з CSV |

### Група виконавців і черга

| Метод і шлях | Хто | Дія |
|---|---|---|
| `GET {c}/participants` | учасник | група |
| `POST {c}/participants` | учасник | приєднатися самому |
| `PUT {c}/participants/{userId}` | `ASSIGN_PARTICIPANTS` | додати іншого |
| `DELETE {c}/participants/{userId}` | сам або `MANAGE_CHORES` | вийти або прибрати |
| `GET {c}/rotation` | учасник | розклад черги |
| `GET {c}/assignment` | учасник | хто відповідальний і до коли |

### Виконання

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST {c}/completions` | поточний відповідальний | відмітити виконання |
| `GET {c}/completions` | учасник | історія |
| `GET {c}/completions/{completionId}` | учасник | один запис |
| `POST {c}/completions/{completionId}/confirmation` | `CONFIRM_COMPLETIONS`, не виконавець | підтвердити або відхилити (`approved`, необов'язковий `comment` для відхилення) |
| `DELETE {c}/completions/{completionId}` | виконавець або `MANAGE_CHORES` | видалити непереглянутий запис |

### Обміни

| Метод і шлях | Хто | Дія |
|---|---|---|
| `POST {c}/swap-requests` | учасник групи | створити (`receiverUserId`, `swapType`, `cycleNumber`) |
| `GET {c}/swap-requests` | учасник | список, фільтр `?status=` |
| `GET {c}/swap-requests/summary` | учасник | кількість за статусами |
| `GET {c}/swap-requests/{requestId}` | учасник | один запит |
| `PUT {c}/swap-requests/{requestId}` | ініціатор, поки `PENDING` | змінити умови |
| `PATCH {c}/swap-requests/{requestId}` | отримувач | прийняти або відхилити (`status`) |
| `DELETE {c}/swap-requests/{requestId}` | ініціатор, поки `PENDING` | скасувати |

`cycleNumber` потрібен лише для `TEMPORARY`.

### Статистика, фото, адміністрування

| Метод і шлях | Хто | Дія |
|---|---|---|
| `GET {h}/statistics?from=…&to=…` | учасник | виконання за період: `from` включно, `to` виключно |
| `POST {h}/image-analyses` | учасник | проаналізувати фото (JPEG, PNG, WEBP) |
| `GET {h}/image-analyses` | учасник | історія, фільтри `zone`, `photoStatus`, `fallback` |
| `POST /admin/audit-log/exports?before=…` | `ADMIN` | експортувати й очистити аудит |

## 5. Обмеження полів

| Поле | Обмеження |
|---|---|
| `displayName` | обов'язкове, до 100 символів |
| `email` | коректний email, до 254 символів |
| `password`, `newPassword` | 8–64 символи, літера, цифра та спеціальний символ |
| назва домівки | обов'язкова, до 120 символів |
| назва обов'язку | обов'язкова, до 120 символів |
| опис обов'язку | до 1000 символів |
| `recurrenceDays` | від 1 до 365 |
| `requiresConfirmation` | обов'язкове |
| `difficulty` | необов'язкове: `EASY`, `MEDIUM` (за замовчуванням), `HARD` |
| `comment` у рішенні щодо виконання | до 500 символів |

Перший рядок CSV для імпорту: `name,description,recurrenceDays,requiresConfirmation`.

## 6. Помилки

Усі помилки мають формат `ProblemDetail` (RFC 9457). Клієнту варто перевіряти поле `code`: воно не змінюється разом із текстом.

```json
{
  "type": "https://orchestrate.example.com/problems/access-denied",
  "title": "Access denied",
  "status": 403,
  "detail": "You do not have permission to perform this operation.",
  "instance": "/api/v1/households/…",
  "timestamp": "2026-10-13T20:04:24Z",
  "code": "ACCESS_DENIED"
}
```

### Загальні

| HTTP | `code` | Причина |
|:-:|---|---|
| 400 | `VALIDATION_FAILED`, `CONSTRAINT_VIOLATION` | дані не пройшли перевірку |
| 400 | `MALFORMED_REQUEST_BODY` | тіло не читається |
| 400 | `MISSING_PARAMETER`, `MISSING_PATH_VARIABLE`, `INVALID_PARAMETER_VALUE`, `INVALID_SORT_PROPERTY`, `BAD_REQUEST` | неправильні параметри |
| 401 | `AUTHENTICATION_REQUIRED` | немає токена |
| 401 | `INVALID_TOKEN`, `INVALID_REFRESH_TOKEN` | токен недійсний |
| 401 | `INVALID_CREDENTIALS` | неправильний логін або пароль |
| 403 | `ACCESS_DENIED` | бракує прав |
| 404 | `RESOURCE_NOT_FOUND` | немає такої адреси |
| 405, 406, 415 | `METHOD_NOT_ALLOWED`, `NOT_ACCEPTABLE`, `UNSUPPORTED_MEDIA_TYPE` | неправильний метод або тип вмісту |
| 409 | `CONCURRENT_MODIFICATION`, `DATA_INTEGRITY_VIOLATION` | дані вже змінені або порушують обмеження бази |
| 413 | `PAYLOAD_TOO_LARGE` | файл завеликий |
| 429 | `RATE_LIMITED` | забагато запитів |
| 500 | `INTERNAL_ERROR` | непередбачена помилка |

### Користувачі та домівки

| HTTP | `code` |
|:-:|---|
| 400 | `OWNERSHIP_TRANSFER_TO_SELF` |
| 403 | `NOT_HOUSEHOLD_OWNER`, `NOT_HOUSEHOLD_MEMBER`, `PERMISSION_ESCALATION_NOT_ALLOWED` |
| 404 | `USER_NOT_FOUND`, `HOUSEHOLD_NOT_FOUND`, `MEMBERSHIP_NOT_FOUND`, `INVITATION_CODE_NOT_FOUND` |
| 409 | `EMAIL_ALREADY_TAKEN`, `INVALID_OLD_PASSWORD`, `ALREADY_HOUSEHOLD_MEMBER`, `HOUSEHOLD_LIMIT_REACHED`, `INVITATION_CODE_EXPIRED` |
| 409 | `OWNER_MUST_TRANSFER_OWNERSHIP`, `CANNOT_REMOVE_OWNER`, `OWNER_PERMISSIONS_IMMUTABLE`, `SELF_PERMISSION_CHANGE_NOT_ALLOWED` |

### Обов'язки та виконання

| HTTP | `code` |
|:-:|---|
| 400 | `EMPTY_FILE`, `INVALID_IMPORT_HEADER`, `INVALID_PERIOD`, `REJECTION_COMMENT_TOO_LONG` |
| 403 | `COMPLETION_DELETE_FORBIDDEN` |
| 404 | `CHORE_NOT_FOUND`, `COMPLETION_NOT_FOUND`, `PARTICIPANT_NOT_FOUND`, `ROTATIONSCHEDULE_NOT_FOUND`, `NO_ROTATION_SCHEDULE` |
| 409 | `ALREADY_PARTICIPANT`, `NOT_HOUSEHOLD_MEMBER`, `NO_ACTIVE_ASSIGNMENT`, `NOT_CURRENT_RESPONSIBLE` |
| 409 | `COMPLETION_ALREADY_EXISTS_FOR_CYCLE`, `COMPLETION_NOT_DELETABLE`, `INVALID_CONFIRMATION_STATUS` |
| 409 | `SELF_CONFIRMATION_NOT_ALLOWED`, `CONFIRMER_NOT_HOUSEHOLD_MEMBER`, `CONFIRMER_LACKS_PERMISSION` |

### Обміни

| HTTP | `code` |
|:-:|---|
| 400 | `INVALID_SWAP_REQUEST_RECIPIENT`, `SAME_USER_SWAP`, `MISSING_CYCLE_NUMBER`, `CYCLE_IN_PAST`, `CYCLE_TOO_FAR` |
| 403 | `NOT_SWAP_REQUEST_INITIATOR`, `NOT_SWAP_REQUEST_RECEIVER` |
| 404 | `SWAP_REQUEST_NOT_FOUND` |
| 409 | `SWAP_REQUEST_ALREADY_EXISTS`, `SWAP_REQUEST_NOT_EDITABLE`, `INVALID_SWAP_REQUEST_STATUS` |
| 409 | `NOT_CHORE_PARTICIPANT`, `NOT_IN_SAME_GROUP`, `USER_NOT_IN_ROTATION`, `UNSUPPORTED_SWAP_TYPE` |
| 409 | `SWAP_CONFLICTS_WITH_SCHEDULED_SWAP`, `SWAP_BLOCKED_BY_PENDING_COMPLETION`, `SWAP_HAS_NO_EFFECT_IN_CYCLE` |

### Фото та аудит

| HTTP | `code` |
|:-:|---|
| 400 | `EMPTY_FILE`, `UNSUPPORTED_IMAGE_TYPE`, `EXPORT_BOUNDARY_IN_FUTURE` |
| 409 | `AUDIT_EXPORT_ALREADY_DONE`, `AUDIT_EXPORT_RUNNING` |

## 7. Swagger і Postman

Специфікацію OpenAPI генерує springdoc з коду.

| Анотація або клас | Що додає в документацію |
|---|---|
| `@Tag` | групу ендпоінтів |
| `@Operation` | опис дії |
| `@ApiResponses` | можливі статуси та коди помилок |
| `@Schema` | опис і приклад поля |
| `OpenApiConfiguration` | авторизацію JWT і схему `ProblemDetail` |

`OpenApiDocumentationTest` перевіряє, що специфікація доступна й містить основні елементи.

| Що | Адреса |
|---|---|
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| OpenAPI (JSON) | `http://localhost:8080/v3/api-docs` |

У `dev` вони відкриті без входу, у `prod` вимкнені. У Swagger UI натисни **Authorize** і встав access-токен.

Колекції Postman лежать у [`postman/`](../postman). Запуск через Newman, коли застосунок уже працює:

```bash
cd postman
npx newman run collection.json -e env.json
npx newman run security.collection.json -e env.json
```
