# Тема 13. Spring AI — спільний звіт команди (групове завдання)

Проєкт **Orchestrate**, модуль `aianalysis`: користувач завантажує фото кімнати, мультимодальна модель
Google Gemini повертає структурований список побутових обов'язків, а кожен аналіз зберігається в історії.

Стек: Java 25, Spring Boot 4.1.1, Spring AI 2.0.1 (`spring-ai-starter-model-google-genai`),
модель `gemini-2.5-flash`.

## 1. Розподіл задач

| Учасник | Зона | Що зроблено |
|---|---|---|
| 1 — Фроленко Валерія | Core Backend | JPA-сутність і репозиторій історії (міграція `V6`), `ChatClient` із системним промптом, мультимодальний сервіс (`.media(...)`, `.entity(...)`). Деталі: [`report-ai-analysis.md`](report-ai-analysis.md) |
| 2 — Яцун Андрій | API і збереження | Fallback у разі помилки моделі з записом у БД, `POST` завантаження з перевіркою формату, `GET` історії з пагінацією та фільтрами (коміт `#28`) |
| 3 — Бойчук Юлія | Тести та документація | Інтеграційний тест, перевірка ендпоінтів через curl, виправлення `500` на невідомому полі сортування, тайм-аут виклику моделі, цей звіт |

## 2. Ендпоінти

Обидва потребують заголовка `Authorization: Bearer <token>`
(токен видає `POST /api/v1/auth/login`).

| Метод і шлях | Призначення |
|---|---|
| `POST /api/v1/image-analyses` (`multipart/form-data`, поле `file`) | Аналіз фото та збереження результату, `201` |
| `GET /api/v1/image-analyses?zone=&photoStatus=&page=&size=&sort=` | Історія: за замовчуванням 20 записів, нові спочатку |

Формат (JPEG, PNG, WebP) визначається за сигнатурою файлу, а не за розширенням чи заголовком.
Максимальний розмір — 5 МБ. Якщо виклик моделі кидає виняток або відповідь не відповідає схемі,
зберігається резервний результат із `fallback = true`, а клієнт отримує `201`, а не `500`.

## 3. Перевірка через curl

Запуск `./gradlew bootRun`, база H2, **без `GEMINI_API_KEY`**, тобто модель недоступна.
Дата перевірки: 29.11.2026. У PowerShell замість `curl` пишіть `curl.exe`.

```bash
curl -H 'Content-Type: application/json' \
  -d '{"displayName":"Curl Check","email":"curl.check@example.com","password":"<password>"}' \
  http://localhost:8080/api/v1/users
curl -H 'Content-Type: application/json' \
  -d '{"username":"curl.check@example.com","password":"<password>"}' \
  http://localhost:8080/api/v1/auth/login          # accessToken -> TOKEN
```

Токен діє 5 хвилин (`security.jwt.expiration-minutes=5`).

### 3.1. Завантаження фото, модель недоступна → fallback

```bash
curl -H "Authorization: Bearer $TOKEN" -F "file=@kitchen.png" \
  http://localhost:8080/api/v1/image-analyses
```

`HTTP 201`:

```json
{
  "id": "4e1df59d-353b-4750-877f-4a1d0f8a66ca",
  "fileName": "kitchen.png",
  "contentType": "image/png",
  "result": {
    "photoStatus": "POOR_QUALITY",
    "dominantZone": "OTHER",
    "summary": "Аналіз тимчасово недоступний, спробуйте пізніше",
    "suggestions": []
  },
  "model": "gemini-2.5-flash",
  "fallback": true,
  "processingTimeMs": 1949,
  "createdAt": "2026-11-29T20:04:51.316743100Z"
}
```

У лозі: `Room photo analysis failed, saving fallback result: Failed to generate content`.

### 3.2. Історія з пагінацією

```bash
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/image-analyses?page=0&size=5"
```

`HTTP 200`:

```json
{
  "content": [
    {
      "id": "4e1df59d-353b-4750-877f-4a1d0f8a66ca",
      "fileName": "kitchen.png",
      "contentType": "image/png",
      "result": {
        "photoStatus": "POOR_QUALITY",
        "dominantZone": "OTHER",
        "summary": "Аналіз тимчасово недоступний, спробуйте пізніше",
        "suggestions": []
      },
      "model": "gemini-2.5-flash",
      "fallback": true,
      "processingTimeMs": 1949,
      "createdAt": "2026-11-29T20:04:51.316743Z"
    }
  ],
  "page": { "size": 5, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

З фільтрами `?zone=KITCHEN&photoStatus=USABLE` той самий запит повернув `200` і порожній `content`,
бо єдиний запис — резервний (`OTHER`, `POOR_QUALITY`).

### 3.3. Помилкові запити

| Запит | Статус | `code` / `detail` |
|---|:-:|---|
| Текстовий файл із назвою `fake.jpg` і типом `image/jpeg` | 400 | `UNSUPPORTED_IMAGE_TYPE`: «Підтримуються лише JPEG, PNG та WebP» |
| Порожній файл | 400 | `EMPTY_FILE`: «Файл порожній» |
| Без токена | 401 | `AUTHENTICATION_REQUIRED` |
| Немає поля `file` | 400 | `Required part 'file' is not present.` |
| Файл 6 МБ | 413 | `Maximum upload size exceeded` |
| `?zone=GARAGE` | 400 | `Failed to convert 'zone' with value: 'GARAGE'` |
| `?sort=unknown`, окремо та разом із `zone=KITCHEN` | 400 | `INVALID_SORT_PROPERTY`: `Unknown sort property: unknown` |

Під час першої перевірки `?sort=unknown` повертав `500`: `PropertyReferenceException` потрапляв
у загальний обробник. У `GlobalExceptionHandler` додано окремий обробник з відповіддю `400`,
яка не називає клас сутності. Після виправлення запит перевірено повторно;
`?sort=createdAt,asc` повертає `200`.

Приклад тіла помилки:

```json
{
  "type": "https://orchestrate.example.com/problems/validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "Підтримуються лише JPEG, PNG та WebP",
  "instance": "/api/v1/image-analyses",
  "timestamp": "2026-11-29T20:04:51.580705100Z",
  "code": "UNSUPPORTED_IMAGE_TYPE"
}
```

### 3.4. Swagger UI

Сторінки `/swagger-ui/index.html` і `/v3/api-docs` без веб-сесії відповідають `302` на `/login`.
Після входу на `/login` обидві повертають `200`, а `/api/v1/image-analyses` є в описі OpenAPI.
Перевірено запитами curl із веб-сесією; кнопку «Try it out» у браузері не перевіряли.
Для викликів API зі Swagger UI треба вставити токен у **Authorize**.

### 3.5. Жива модель

Окремий запуск 29.11.2026 з `GEMINI_API_KEY` у `../../../.env` (порт 8090, бо 8080 був зайнятий).
Замість особистого фото надіслано згенеровану картинку: однотонне світле тло з коричневим прямокутником.

Запит 3.1 → `HTTP 201` (1,8 с):

```json
{
  "id": "2e38f6bc-d624-47ef-962d-95b18acba1d0",
  "fileName": "kitchen.png",
  "contentType": "image/png",
  "result": {
    "photoStatus": "NOT_A_ROOM",
    "dominantZone": "OTHER",
    "summary": "На фото зображено однотонний фон світлого кольору з коричневим прямокутником внизу. Це не схоже на кімнату в будинку.",
    "suggestions": []
  },
  "model": "gemini-2.5-flash",
  "fallback": false,
  "processingTimeMs": 1740,
  "createdAt": "2026-11-29T21:09:00.486010300Z"
}
```

`GET /api/v1/image-analyses?page=0&size=5` після цього повернув `200` із цим записом
(`totalElements: 1`, `fallback: false`).

Успішну відповідь зі статусом `USABLE` і пропозиціями обов'язків через HTTP не отримували, бо фото
справжньої кімнати не надсилали. Такий результат перевірявся раніше на рівні сервісу
([`report-ai-analysis.md`](report-ai-analysis.md), розділ 7): спальня → `USABLE`, `BEDROOM`,
6 пропозицій (близько 13 с).

## 4. Інтеграційний тест

`../../../src/test/java/genius/project/orchestrate/integration/ImageAnalysisApiIntegrationTest.java`

`@SpringBootTest` + `MockMvc`. Замінено лише `ChatModel` (`@MockitoBean`): security, контролер,
сервіс, `ChatClient`, мапінг `.entity()`, JPA і міграції Flyway працюють по-справжньому.

| Сценарій | Що перевіряється |
|---|---|
| Успішне завантаження PNG | `201`, поля відповіді та всі значущі стовпці рядка в `image_analyses` |
| Вміст запиту до моделі | Системний промпт, JSON-схема, байти зображення; тип `image/jpeg` визначено за вмістом, хоча клієнт надіслав `application/octet-stream` |
| WebP | Приймається та зберігається |
| Виняток моделі | `201`, `fallback = true`, резервний рядок у БД |
| Некоректна відповідь (4 випадки) | Не JSON, невідомий enum, порожній `summary`, `recurrenceDays = 0` → fallback |
| Непідтримуваний вміст, порожній файл | `400`, рядків немає, модель не викликалась |
| Без токена | `401` на `POST` і `GET` |
| Історія | Пагінація, сортування (нові спочатку), фільтри окремо та разом |
| Невідоме поле сортування (2 випадки) | `400` `INVALID_SORT_PROPERTY` з фільтром і без нього |

Для очищення між тестами в `../../../src/test/resources/sql/reset-data.sql` додано `DELETE FROM image_analyses`.

### Результат запуску

Повний набір `./gradlew test` на PostgreSQL у Testcontainers: **667 тестів застосунку та 12 тестів
стартера сповіщень, 0 помилок, 0 пропущених**. Серед них 14 запусків тесту з цього розділу.
Браузерні тести `e2eTest` (`*E2EIT`) не запускалися.

Лише цей тест:

```bash
./gradlew :test --tests '*ImageAnalysisApiIntegrationTest'
```

## 5. Налаштування

Ключ береться зі змінної оточення `GEMINI_API_KEY` або з `../../../.env` (не комітиться).
Без ключа застосунок стартує, а кожен аналіз повертає fallback. Це стосується й профілю `prod`:
`ProdProfileNotificationTest` піднімає його без `GEMINI_API_KEY`. Тому твердження про обов'язковий
ключ у `prod` з [`report-ai-analysis.md`](report-ai-analysis.md) не підтверджується.

Тайм-аут виклику моделі — `orchestrate.ai.timeout=PT30S`; після нього зберігається fallback.
В автоконфігурації Spring AI 2.0.1 такої властивості немає, тому застосунок створює власний бін
`com.google.genai.Client` (`GeminiClientConfiguration`). Кількість спроб SDK обмежено двома:
з типовими повторами fallback запізнювався на 10–13 с після тайм-ауту (заміряно з тайм-аутом 5 с).
`GeminiClientTimeoutTest` перевіряє це зі справжніми клієнтом і моделлю проти локального сервера,
який не відповідає.

## 6. Відомі обмеження

- **Історія спільна для всіх користувачів.** У `image_analyses` немає власника, тому кожен
  автентифікований користувач бачить назви файлів і результати інших.
