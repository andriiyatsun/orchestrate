# Звіт: AI-аналіз фото кімнат у Orchestrate (пункти 1–2 групового завдання)

## 1. Що реалізовано

Новий модуль `aianalysis` у проєкті Orchestrate. Користувач передає фото кімнати, мультимодальна модель Google Gemini аналізує його і повертає структурований результат: чи придатне фото, яка це зона, короткий опис і список запропонованих побутових обов'язків. Кожен аналіз зберігається в базі даних як запис в історії.

| Пункт завдання | Що зроблено |
|---|---|
| 1. JPA-сутність і репозиторій історії аналізів | Таблиця `image_analyses`, сутність `ImageAnalysisEntity`, репозиторій `ImageAnalysisRepository` |
| 2. Сервіс мультимодального аналізу | `ImageAnalysisService`: передає зображення в `ChatClient` через `.media(...)`, мапить відповідь у Java Record через `.entity(...)` |

Не входить у цю частину: резервне значення при помилці моделі (пункт 3), ендпоінти завантаження та історії (пункт 4), тести й загальний звіт.

## 2. Як це працює

1. Викликається `ImageAnalysisService.analyzeRoomPhoto(fileName, contentType, bytes)`.
2. Сервіс надсилає в Gemini системний промпт, текст запиту і саме зображення (`.media(mimeType, resource)`).
3. Spring AI додає до запиту JSON-схему Record `RoomAnalysisResult` і десеріалізує відповідь моделі через `.entity(RoomAnalysisResult.class)`.
4. Результат перевіряється через Jakarta Validation. Якщо відповідь порушує схему, кидається `InvalidModelResponseException`.
5. Запис зберігається в `image_analyses` разом із часом обробки та назвою моделі.
6. Сервіс повертає `ImageAnalysisResponse`.

Сервіс навмисно не позначений `@Transactional`: виклик моделі триває секунди, і тримати на цей час з'єднання з БД не можна. Запис у БД виконується окремою короткою транзакцією репозиторію після отримання відповіді.

## 3. Структурований результат

```
RoomAnalysisResult
  photoStatus:  USABLE | POOR_QUALITY | NOT_A_ROOM
  dominantZone: KITCHEN | BATHROOM | LIVING_ROOM | BEDROOM | HALLWAY | BALCONY | OTHER
  summary:      короткий опис фото (до 500 символів)
  suggestions:  до 8 елементів ChoreSuggestion

ChoreSuggestion
  name:             назва обов'язку (до 120 символів)
  description:      опис (до 300 символів)
  recurrenceDays:   інтервал повторення в днях, 1–365
  estimatedMinutes: орієнтовний час, 1–240 хвилин
  zone:             RoomZone
```

Поля `name`, `description` і `recurrenceDays` збігаються з `ChoreCreateRequest`, тому пропозиції можна перетворити на справжні обов'язки. Значення `photoStatus` і `zone` є enum, тому модель може повернути лише допустимі значення. Якщо фото не кімната або розмите, модель повертає порожній список пропозицій.

## 4. База даних

Міграція `V6__image_analyses.sql` створює таблицю `image_analyses`:

| Стовпець | Призначення |
|---|---|
| `id` | ідентифікатор (UUID) |
| `file_name`, `content_type` | назва файлу та MIME-тип |
| `photo_status`, `dominant_zone` | окремі стовпці з індексами та CHECK-обмеженнями для фільтрації історії |
| `summary` | короткий опис фото |
| `suggestions_json` | знімок списку пропозицій у вигляді JSON-рядка (до 8000 символів) |
| `model` | модель, яка виконала аналіз |
| `fallback` | `true`, якщо результат узято з резервного значення (використовується в пункті 3) |
| `processing_time_ms` | час обробки |
| `created_at` | момент збереження |

Список пропозицій лежить в одному стовпці, бо він лише читається, і пошуку за його елементами немає. Репозиторій має пагінацію та методи `findByDominantZone`, `findByPhotoStatus` і їх комбінацію для пункту 4.

## 5. Налаштування

- Залежність: `spring-ai-starter-model-google-genai`, Spring AI BOM 2.0.1 (Spring Boot 4.1.1, Java 25).
- Модель: `gemini-2.5-flash`, `temperature=0.2` (`application.properties`).
- Ключ API береться зі змінної оточення `GEMINI_API_KEY` або з файлу `../../../.env` у корені проєкту (`spring.config.import=optional:file:.env[.properties]`). Файл `../../../.env` не комітиться.
- Для локального запуску без ключа задано нейтральне значення за замовчуванням, щоб застосунок і тести стартували.
- У профілі `prod` ключ обов'язковий: без нього застосунок не стартує.
- `../../../docker-compose.yml` передає `GEMINI_API_KEY` у контейнер, у `../../../.env.example` додано приклад рядка.
- `ChatClient`-бін створюється в `AiClientConfiguration` із системним промптом англійською. Мова результату (summary, name, description) задана українською окремим правилом.

## 6. Структура файлів

```
src/main/java/genius/project/orchestrate/aianalysis/
  ImageAnalysisService.java        публічний інтерфейс модуля
  RoomZone.java, PhotoStatus.java  enum
  dto/                             RoomAnalysisResult, ChoreSuggestion, ImageAnalysisResponse
  exception/                       InvalidModelResponseException
  internal/                        AiClientConfiguration, ImageAnalysisEntity,
                                   ImageAnalysisRepository, ImageAnalysisServiceImpl
src/main/resources/db/migration/V6__image_analyses.sql
```

## 7. Як перевірено

Перевірка проводилась тимчасовим інтеграційним тестом із реальним викликом Gemini (після перевірки тест видалено).

| Фото | Результат |
|---|---|
| Спальня | `USABLE`, `BEDROOM`, 6 пропозицій українською (застелити ліжко, пропилососити килим, витерти пил тощо), час обробки близько 13 с |
| Кіт | `NOT_A_ROOM`, `OTHER`, порожній список пропозицій, час обробки близько 6,5 с |

В обох випадках запис збережено в `image_analyses` з `fallback=false`, а застосунок стартує з новою міграцією без помилок валідації схеми.

## 8. Обмеження

- Виклик моделі займає від 6 до 13 секунд. Модель Gemini 2.5 Flash за замовчуванням виконує внутрішнє «обдумування» перед відповіддю. Його можна скоротити налаштуванням `thinking-budget`, але вплив на якість не вимірювався.
- Безкоштовний тариф Gemini має ліміти запитів, а фото відправляються в сервіс Google. Особисті фото для перевірки не варто використовувати.
- Автоматичних тестів без реальної моделі ще немає, вони входять у наступний блок завдання.
