# Orchestrate

Застосунок для справедливого розподілу побутових обов'язків між мешканцями спільного домогосподарства:
мешканці добровільно приєднуються до обов'язків, відповідальний на поточний цикл визначається ротацією,
виконання може потребувати підтвердження, а чергу можна обміняти з іншим учасником.

Цей документ описує **статуси, бізнес-правила, скінченні автомати (FSM), стратегії обміну чергою** та **модель домогосподарств**:

- [`ConfirmationStatus`](#1-confirmationstatus--підтвердження-виконання) — статус підтвердження виконання обов'язку;
- [`SwapRequestStatus`](#2-swaprequeststatus--запит-на-обмін-чергою) — статус запиту на обмін чергою;
- [`Swap strategies`](#3-swap-strategies--стратегії-обміну-чергою) — патерн Strategy для варіантів обміну (`PERMANENT` / `TEMPORARY`);
- [`Household і User`](#4-household-і-user--домогосподарства-членство-права) — домогосподарства, членство, права учасників і коди запрошення.

## Зміст

- [Загальний підхід](#загальний-підхід)
- [1. ConfirmationStatus](#1-confirmationstatus--підтвердження-виконання)
- [2. SwapRequestStatus](#2-swaprequeststatus--запит-на-обмін-чергою)
- [3. Swap strategies — стратегії обміну чергою](#3-swap-strategies--стратегії-обміну-чергою)
- [4. Household і User — домогосподарства, членство, права](#4-household-і-user--домогосподарства-членство-права)
- [Документація API: Swagger UI](#документація-api-swagger-ui)
- [Автотести API: Postman і Newman](#автотести-api-postman-і-newman)
- [Обробка помилок](#обробка-помилок)
- [Межі модулів](#межі-модулів)
- [Де що лежить у коді](#де-що-лежить-у-коді)
- [Тести](#тести)
- [Як змінювати автомат](#як-змінювати-автомат)
- [Відомі обмеження](#відомі-обмеження)
- [Спільний стартер сповіщень і профілі dev/prod](#спільний-стартер-сповіщень-і-профілі-devprod)
- [Облікові записи та паролі](#облікові-записи-та-паролі)
- [Розгортання: Docker Compose](#розгортання-docker-compose)
- [Аудит бізнес-операцій](#аудит-бізнес-операцій)

Веб-інтерфейс на Thymeleaf: сторінки, фрагменти, стилі — окремий документ: [`docs/web-ui.md`](docs/web-ui.md).

Кеш, Spring Batch і метрики — окремий документ: [`docs/cache-and-batch.md`](docs/cache-and-batch.md).

Схема бази даних і правила роботи з БД — окремий документ: [`README-db.md`](README-db.md).

---

## Загальний підхід

Життєвий цикл кожної сутності змодельовано як скінченний автомат: сутність завжди перебуває в одному зі
скінченної множини станів, а зміна стану дозволена лише за наперед визначеними правилами.

1. **Граф переходів живе в домені.** Кожен enum має метод `canTransitionTo(next)`, реалізований через
   `switch`-вираз **без `default`**. Якщо додати нове значення enum'а, проєкт перестане компілюватися,
   доки для нього не буде описано переходи.
2. **Сервіс перевіряє перехід до збереження.** Перед тим як записати новий статус (і перед будь-якими
   побічними ефектами: ротацією, публікацією події), сервіс викликає `canTransitionTo`.
3. **Порушення = типізований виняток.** Недозволений перехід кидає `InvalidStateTransitionException`
   (для кожного автомата — свій спадкоємець), який `GlobalExceptionHandler` перетворює на
   **HTTP 409 Conflict** із тілом `ProblemDetail` (RFC 9457): будь-який конфлікт зі станом ресурсу
   дає 409, а `422` для цього не використовується.
4. **Початковий стан — не перехід.** Статус, з яким запис створюється, задається бізнес-логікою створення;
   `canTransitionTo` описує лише зміни вже існуючого запису.
5. **Переходи «в себе» заборонені.** `PENDING → PENDING`, `CONFIRMED → CONFIRMED` тощо недозволені:
   повторна дія над уже розглянутим записом — це помилка, а не «ідемпотентний успіх».

---

## 1. ConfirmationStatus — підтвердження виконання

`ConfirmationStatus` — поле `status` запису `ChoreCompletion` (факт виконання обов'язку одним із учасників).

### Стани

| Стан | Значення | Початковий | Кінцевий |
|---|---|:-:|:-:|
| `NOT_REQUIRED` | Обов'язок не потребує підтвердження; виконання завершене одразу | так | так |
| `PENDING` | Виконавець відмітив виконання, очікується рішення підтверджувача | так | ні |
| `CONFIRMED` | Виконання підтверджено | ні | так |
| `REJECTED` | Підтвердження відхилено | ні | так |

### Діаграма

```mermaid
stateDiagram-v2
    [*] --> PENDING: markCompleted, requiresConfirmation = true
    [*] --> NOT_REQUIRED: markCompleted, requiresConfirmation = false
    PENDING --> CONFIRMED: approved = true
    PENDING --> REJECTED: approved = false
    CONFIRMED --> [*]
    REJECTED --> [*]
    NOT_REQUIRED --> [*]
```

### Матриця переходів

Рядок — поточний стан, стовпець — цільовий. ✅ — дозволено, ❌ — заборонено (`InvalidConfirmationStatusException`).

| з \ у | `NOT_REQUIRED` | `PENDING` | `CONFIRMED` | `REJECTED` |
|---|:-:|:-:|:-:|:-:|
| **`NOT_REQUIRED`** | ❌ | ❌ | ❌ | ❌ |
| **`PENDING`** | ❌ | ❌ | ✅ | ✅ |
| **`CONFIRMED`** | ❌ | ❌ | ❌ | ❌ |
| **`REJECTED`** | ❌ | ❌ | ❌ | ❌ |

Єдиний дозволений перехід — розгляд запису у стані `PENDING`. Усі три інші стани кінцеві.

### Статистика виконань і дедлайн циклу

- `GET /api/v1/households/{householdId}/statistics?from=…&to=…` — обов'язкові ISO-8601 `Instant`; `from` включно, `to` виключно, за `completedAt`. Якщо `from` не раніше `to` — 400 `INVALID_PERIOD`. Доступ лише мешканцю дому (`@householdAccess.isMember`).
- Враховуються лише статуси `CONFIRMED` і `NOT_REQUIRED`. `PENDING` і `REJECTED` не рахуються.
- У відповіді всі поточні мешканці дому, зокрема з `totalCount = 0` і порожнім `byChore`; колишні мешканці не показуються. `byChore` містить лише обов'язки з `count > 0`, із назвою обов'язку. Порядок стабільний: `members` за `userId`, `byChore` за `choreId`.
- Дані беруться трьома запитами (агрегат виконань, обов'язки дому, мешканці), а не по запиту на мешканця.
- `GET /api/v1/households/{householdId}/chores/{choreId}/assignment` додатково повертає `dueAt` = `cycleStartedAt + recurrenceDays` днів і `overdue` = `clock.instant().isAfter(dueAt)`. Час не змінює відповідального: прострочений цикл лише позначається. Якщо даних для дедлайну немає, `dueAt = null` і `overdue = false`. Для обов'язку з порожньою групою виконання відповідь теж `200`, але з `currentResponsible = null`: це стан, що потребує уваги, а не відсутній ресурс. Відмітка виконання в такому стані й далі дає `409 NO_ACTIVE_ASSIGNMENT`.

### Як виникають статуси та що відбувається при переході

| Момент | Статус запису | Ініціатор і API | Наслідки |
|---|---|---|---|
| Створення запису, обов'язок **потребує** підтвердження | `PENDING` | Поточний відповідальний, `POST /api/v1/households/{householdId}/chores/{choreId}/completions` | Ротація **не** рухається |
| Створення запису, обов'язок **не потребує** підтвердження | `NOT_REQUIRED` | Те саме | Ротація одразу переходить до наступного учасника |
| `PENDING → CONFIRMED` | `CONFIRMED` | Підтверджувач, `POST .../completions/{completionId}/confirmation` з `approved = true` | Ротація переходить до наступного учасника |
| `PENDING → REJECTED` | `REJECTED` | Те саме з `approved = false` | Ротація **не** змінюється |

### Бізнес-правила

| № | Правило |
|---|---|
| BR-C1 | Відмітити виконання може лише поточний відповідальний за цикл (`NOT_CURRENT_RESPONSIBLE`) і лише коли у групи є відповідальний (`NO_ACTIVE_ASSIGNMENT`). |
| BR-C2 | Початковий статус визначається атрибутом обов'язку `requiresConfirmation`: `true` → `PENDING`, `false` → `NOT_REQUIRED`. |
| BR-C3 | Рішення (`CONFIRMED` / `REJECTED`) можна ухвалити **лише** для запису у стані `PENDING`. Записи `NOT_REQUIRED`, `CONFIRMED`, `REJECTED` незмінні. |
| BR-C4 | Рішення **не може** ухвалювати сам виконавець (`SELF_CONFIRMATION_NOT_ALLOWED`). Належність підтверджувача до групи виконання цього обов'язку не вимагається. |
| BR-C5 | Підтверджений запис (`CONFIRMED`) завершує цикл: відповідальним стає наступний учасник групи за ротацією. |
| BR-C6 | Відхилений запис (`REJECTED`) цикл не завершує: відповідальним лишається той самий учасник. Він може відмітити виконання знову — це створює **новий** запис `ChoreCompletion` (`PENDING`), а відхилений лишається в історії. |
| BR-C7 | Кінцевий статус не можна змінити повторним запитом: повторне підтвердження, повторне відхилення, а також «передумав» (`REJECTED → CONFIRMED` і навпаки) дають `409`. |
| BR-C10 | Підтверджувати або відхиляти може лише учасник дому цього обов'язку (`CONFIRMER_NOT_HOUSEHOLD_MEMBER`, 409) з правом `CONFIRM_COMPLETIONS` (`CONFIRMER_LACKS_PERMISSION`, 409). Власник дому має всі права. Учасником групи виконання обов'язку бути не обов'язково. |
| BR-C8 | На один цикл ротації — щонайбільше одне виконання, яке не відхилено. Запис зберігає `cycleNumber` циклу, у якому його створено; повторна відмітка в тому самому циклі дає 409 `COMPLETION_ALREADY_EXISTS_FOR_CYCLE`, а від одночасних повторів додатково захищає частковий унікальний індекс `uq_chore_completions_chore_cycle`. Після `REJECTED` відмітити можна знову. |
| BR-C9 | Підтвердження просуває ротацію лише тоді, коли виконання належить поточному циклу **і** його виконавець досі є поточним відповідальним (обидва значення з одного читання розкладу). Інакше статус змінюється, але `advance` не викликається. Виконання без `cycleNumber` (створені до міграції `V8`) поводяться як раніше — ротація просувається. |

Кінцеві статуси незмінні, тому статистика участі (агрегувальні запити над `ChoreCompletion`) не «пливе»
заднім числом.

---

## 2. SwapRequestStatus — запит на обмін чергою

`SwapRequestStatus` — поле `status` запису `SwapRequest`: пропозиція одного учасника групи виконання
обов'язку обмінятися чергою з іншим учасником тієї самої групи.

### Стани

| Стан | Значення | Початковий | Кінцевий |
|---|---|:-:|:-:|
| `PENDING` | Запит створено, очікується відповідь отримувача | так | ні |
| `ACCEPTED` | Отримувач погодився; обмін виконується | ні | так |
| `REJECTED` | Отримувач відмовив; черга не змінюється | ні | так |

### Діаграма

```mermaid
stateDiagram-v2
    [*] --> PENDING: createSwapRequest
    PENDING --> ACCEPTED: отримувач приймає
    PENDING --> REJECTED: отримувач відхиляє
    ACCEPTED --> [*]
    REJECTED --> [*]
```

### Матриця переходів

| з \ у | `PENDING` | `ACCEPTED` | `REJECTED` |
|---|:-:|:-:|:-:|
| **`PENDING`** | ❌ | ✅ | ✅ |
| **`ACCEPTED`** | ❌ | ❌ | ❌ |
| **`REJECTED`** | ❌ | ❌ | ❌ |

Так само, як і в `ConfirmationStatus`, єдиний дозволений перехід — розгляд запису у початковому стані.
Зокрема, повернути запит у `PENDING` не можна, а повторна відповідь тим самим статусом
(`ACCEPTED → ACCEPTED`) — помилка.

### Як виникають статуси та що відбувається при переході

| Момент | Статус запису | Ініціатор і API | Наслідки |
|---|---|---|---|
| Створення запиту | `PENDING` | Учасник групи, `POST /api/v1/households/{householdId}/chores/{choreId}/swap-requests` | Нічого не змінюється в черзі |
| `PENDING → ACCEPTED` | `ACCEPTED` | Отримувач, `PATCH /api/v1/households/{householdId}/chores/{choreId}/swap-requests/{requestId}` зі `status = ACCEPTED` | Публікується `TurnSwapRequestedEvent` → синхронний слухач модуля `chore` виконує `swap`: два учасники міняються місцями в черзі; якщо відповідальним був ініціатор, відповідальність переходить до отримувача в тому самому циклі |
| `PENDING → REJECTED` | `REJECTED` | Отримувач, той самий `PATCH` зі `status = REJECTED` | Подія **не** публікується, черга не змінюється |

### API

| Метод | Шлях | Хто | Що робить |
|---|---|---|---|
| POST | `/api/v1/households/{householdId}/chores/{choreId}/swap-requests` | учасник групи | створити запит (`PENDING`) → 201 |
| GET | `.../swap-requests[?status=PENDING]` | учасник дому | список запитів обов'язку (з фільтром за статусом) |
| GET | `.../swap-requests/{requestId}` | учасник дому | один запит |
| GET | `.../swap-requests/summary` | учасник дому | кількість запитів за статусами |
| PUT | `.../swap-requests/{requestId}` | ініціатор, статус `PENDING` | замінити умови (`swapType`, `cycleNumber`) |
| PATCH | `.../swap-requests/{requestId}` | отримувач | відповідь `ACCEPTED` / `REJECTED` (FSM) |
| DELETE | `.../swap-requests/{requestId}` | ініціатор, статус `PENDING` | скасувати запит → 204 |

Усі методи `SwapRequestService` позначені `@RequireMember`; сервіс звіряє дім обов'язку з `householdId`
у шляху, тож обов'язок іншого дому дає 404 `CHORE_NOT_FOUND`.

### Бізнес-правила

| № | Правило |
|---|---|
| BR-S1 | Ініціатор і отримувач мають бути різними людьми (`INVALID_SWAP_REQUEST_RECIPIENT`). |
| BR-S2 | І ініціатор, і отримувач мають бути учасниками групи виконання саме цього обов'язку (`NOT_CHORE_PARTICIPANT`). |
| BR-S3 | Між тією самою парою (ініціатор → отримувач) для одного обов'язку може бути лише один запит у стані `PENDING` (`SWAP_REQUEST_ALREADY_EXISTS`). Після переходу запиту в кінцевий стан можна створити новий. |
| BR-S4 | Відповісти на запит може лише його **отримувач** (`NOT_SWAP_REQUEST_RECEIVER`, HTTP 403). Ця перевірка виконується **до** перевірки автомата. |
| BR-S5 | Запит має належати саме тому обов'язку, що вказаний у шляху; інакше він «не знайдений» (`SWAP_REQUEST_NOT_FOUND`). |
| BR-S6 | Відповісти можна лише на запит у стані `PENDING`; `ACCEPTED` і `REJECTED` незмінні. |
| BR-S7 | Тільки перехід `PENDING → ACCEPTED` змінює чергу й публікує подію. Невдала спроба (`409`) подій не породжує. |
| BR-S8 | Змінювати або видаляти запит може лише його ініціатор (`NOT_SWAP_REQUEST_INITIATOR`, 403). Перевірка виконується після пошуку запиту й до зміни стану. |
| BR-S9 | Змінювати або видаляти можна лише запит у стані `PENDING` (`SWAP_REQUEST_NOT_EDITABLE`, 409); `ACCEPTED` і `REJECTED` незмінні. |
| BR-S10 | При заміні умов `TEMPORARY` проходить ту саму перевірку `cycleNumber`, що й при створенні (`MISSING_CYCLE_NUMBER` / `CYCLE_IN_PAST` / `CYCLE_TOO_FAR`); для `PERMANENT` `cycleNumber` зберігається як `null`. |
| BR-S11 | Ідентифікатор запиту генерує застосунок (`UUID.randomUUID()`) і передає його в БД; `@GeneratedValue` не використовується. `createdAt` — це `Instant`, у JSON він віддається в ISO-8601 із `Z`, у БД зберігається як `TIMESTAMP WITH TIME ZONE`. |

---

## 3. Swap strategies — стратегії обміну чергою

Обмін чергою (ротацією) реалізовано патерном **Strategy**: алгоритми `PERMANENT` і `TEMPORARY`
винесені в окремі класи, а `RotationServiceImpl` обирає потрібну стратегію за `SwapType` без `if/else` і без `@Qualifier`.

`SwapType` містить лише два значення:

```java
public enum SwapType {
    PERMANENT,
    TEMPORARY
}
```

### Як зібрано стратегії

Spring інжектить `List<SwapStrategy>` у конструктор `RotationServiceImpl`. Сервіс будує
`Map<SwapType, SwapStrategy>` за ключем `getSwapType()`. Додати нову стратегію = додати `@Component`,
що реалізує `SwapStrategy`; жодних змін у сервісі чи `@Qualifier` не потрібно.

```java
// конструктор RotationServiceImpl
RotationServiceImpl(RotationRepository rotationRepository,
                    ScheduledSwapRepository scheduledSwapRepository,
                    List<SwapStrategy> strategies) {
    this.rotationRepository = rotationRepository;
    this.scheduledSwapRepository = scheduledSwapRepository;
    this.strategies = strategies.stream()
            .collect(Collectors.toMap(SwapStrategy::getSwapType, Function.identity()));
}
```

### Контракти

| Тип | Призначення |
|---|---|
| `SwapStrategy` | Інтерфейс: `getSwapType()`, `execute(RotationSchedule current, UUID fromUserId, UUID toUserId, Integer cycleNumber)` |
| `SwapOutcome` (sealed) | `ApplyNow(schedule)` — одразу змінити ротацію; `ScheduleForCycle(scheduled)` — відкласти на цикл |

Логіка «поміняти двох учасників місцями» живе в домені: `RotationSchedule.swapParticipants(a, b)`.
Саме там перевіряються `SAME_USER_SWAP` і `USER_NOT_IN_ROTATION` (для `PERMANENT`); `TemporarySwapStrategy`
дублює ці перевірки у своєму `validate`, бо не викликає `swapParticipants` одразу.

### Стратегії

| Стратегія | `SwapType` | Що робить | Результат |
|---|---|---|---|
| `PermanentSwapStrategy` | `PERMANENT` | Викликає `current.swapParticipants(from, to)`: міняє двох у `baseOrder`, `currentIndex` **не** змінюється, тому якщо відповідальний брав участь — відповідальність **негайно** переходить до іншого учасника в тому самому циклі; цикл не змінюється | `ApplyNow` |
| `TemporarySwapStrategy` | `TEMPORARY` | `baseOrder` **не** чіпає; зберігає `ScheduledSwap` на вказаний `cycleNumber`. Запис діє лише у своєму циклі: відповідального обчислює `RotationSchedule.responsibleWith(...)`, тому після переходу на наступний цикл діє знову базовий порядок | `ScheduleForCycle` |

### Бізнес-правила стратегій

| № | Правило |
|---|---|
| BR-R1 | Ініціатор і отримувач — різні люди (`SAME_USER_SWAP`); обидва мають бути в ротації (`USER_NOT_IN_ROTATION`). Для `PERMANENT` перевірка в `RotationSchedule.swapParticipants`; для `TEMPORARY` — у `TemporarySwapStrategy.validate`. |
| BR-R2 | `TEMPORARY` вимагає `cycleNumber` (`MISSING_CYCLE_NUMBER`). Створення `SwapRequest` додатково перевіряє, що цикл у майбутньому і не далі ніж `MAX_CYCLE_LOOKAHEAD` (10) циклів (`CYCLE_IN_PAST`, `CYCLE_TOO_FAR`) у `SwapRequestServiceImpl.resolveCycleNumber`. Стратегія сама перевіряє лише `null` і «цикл не в минулому». |
| BR-R3 | Після `PENDING → ACCEPTED` у модулі `swap` публікується `TurnSwapRequestedEvent`; слухач у модулі `chore` (`@EventListener`, синхронний) викликає `RotationService.swap(...)`, який делегує відповідній стратегії. Слухач працює в тій самій транзакції, що й зміна статусу, тому зміна порядку ротації є частиною прийняття обміну: якщо `swap` падає, запит лишається `PENDING`. Невідомий `SwapType` → `UNSUPPORTED_SWAP_TYPE`. |
| BR-R4 | Тимчасові обміни **не** переписують `baseOrder`: `RotationServiceImpl.getSchedule`, `getCurrentAssignment` і `currentResponsible` обчислюють відповідального через `RotationSchedule.responsibleWith(swapsOfCurrentCycle)`. `advance` лише збільшує цикл і зсуває індекс, а `deleteExpired(choreId, newCycleNumber)` прибирає записи **старіших** циклів; записи поточного циклу лишаються, доки цикл триває. |
| BR-R5 | Тимчасовий обмін приймається лише для циклу, який ще не настав: інакше він нічого не змінить (`CYCLE_IN_PAST`, 400). Другий обмін того самого циклу, у якому бере участь хтось із пари, відхиляється (`SWAP_CONFLICTS_WITH_SCHEDULED_SWAP`, 409). |
| BR-R6 | Постійний обмін не приймається, поки в поточному циклі є виконання `PENDING` і хтось із пари є відповідальним — за базовим порядком або з урахуванням тимчасового обміну (`SWAP_BLOCKED_BY_PENDING_COMPLETION`, 409). Виконання без `cycle_number` не враховується. |
| BR-R7 | Дубль шукається в обидва боки пари: `A → B` і `B → A` для того самого обов'язку, того самого типу обміну і (для `TEMPORARY`) того самого циклу — це один запит (`SWAP_REQUEST_ALREADY_EXISTS`, 409). |
| BR-R8 | Тимчасовий обмін, який нічого не змінить, відхиляється при створенні: відповідальний за базовим порядком у вказаному циклі мусить бути одним із пари (`SWAP_HAS_NO_EFFECT_IN_CYCLE`, 409). Перевірка виконується лише при створенні. |

### Потік для обміну через запит

```
POST /swap-requests          → SwapRequestService (статус PENDING; resolveCycleNumber для TEMPORARY)
PATCH ... status=ACCEPTED    → canTransitionTo + publish TurnSwapRequestedEvent
                                 ↓ (синхронно, та сама транзакція)
@EventListener               → RotationService.swap(type=PERMANENT|TEMPORARY)
                                 ↓
Map<SwapType, SwapStrategy>  → PermanentSwapStrategy | TemporarySwapStrategy
                                 ↓
SwapOutcome                  → ApplyNow → save schedule
                             → ScheduleForCycle → save ScheduledSwap

після коміту, асинхронно:
@ApplicationModuleListener   → ChoreNotificationListener (сповіщення про обмін)
```

### Де що лежить

| Що | Де |
|---|---|
| `SwapStrategy`, `SwapOutcome` | `chore/internal/service/strategy/` |
| `PermanentSwapStrategy` | `.../PermanentSwapStrategy.java` |
| `TemporarySwapStrategy` | `.../TemporarySwapStrategy.java` |
| `RotationSchedule.swapParticipants` | `chore/internal/domain/RotationSchedule.java` |
| Вибір стратегії | `RotationServiceImpl.swap` |
| Відповідальний з урахуванням тимчасових обмінів | `RotationSchedule.responsibleWith`, `RotationServiceImpl.responsible` |
| Базовий відповідальний за циклом | `RotationSchedule.baseResponsibleAtCycle` |
| Тести стратегій | `chore/internal/service/strategy/*SwapStrategyTest` |

---

## 4. Household і User — домогосподарства, членство, права

Модуль `user` зберігає профілі користувачів. Модуль `household` відповідає за домогосподарства, членство
(`Membership`), права учасників (`MembershipPermission`) і коди запрошення (`InvitationCode`).
`household` залежить від `user` лише через `UserClient` (`user/client`), а `user` про `household` не знає,
тому циклу між модулями немає. Той, хто виконує дію, визначається через `CurrentUserProvider`, як і в модулі `swap`.

Один `User` може бути учасником багатьох `Household`: кожне членство — окремий запис `Membership`
(`householdId`, `userId`, `permissions`, `joinedAt`).

### API

| Метод | Шлях | Хто може | Що робить |
|---|---|---|---|
| POST | `/api/v1/users` | будь-хто | Реєстрація користувача (`displayName`, `email`, `password` 12–128 символів; пароль зберігається як Argon2id-хеш і не повертається) → 201 |
| GET | `/api/v1/users`, `/api/v1/users/{userId}` | будь-хто | Список (без видалених) / один користувач (анонімізовані дані видаленого) |
| PUT | `/api/v1/users/{userId}` | сам користувач або `ADMIN` | Змінити профіль (`displayName`, `email`); після зміни email потрібен новий вхід |
| POST | `/api/v1/users/{userId}/password` | лише сам користувач | Змінити пароль (`oldPassword`, `newPassword`) → 204 |
| DELETE | `/api/v1/users/{userId}` | сам користувач або `ADMIN` | Видалити користувача (анонімізація) → 204 |
| GET | `/api/v1/users/{userId}/households` | будь-хто | Усі доми користувача з ознакою `owner` і правами |
| POST | `/api/v1/households` | зареєстрований користувач | Створити дім (`name`); творець стає власником, у відповіді одразу `inviteCode` і `inviteCodeExpiresAt` → 201 |
| PUT | `/api/v1/households/{householdId}` | власник | Перейменувати дім (`name`, ті самі обмеження, що й при створенні) |
| GET | `/api/v1/households/{householdId}` | учасник | Дім з `owner` (`id`, `displayName`) |
| DELETE | `/api/v1/households/{householdId}` | власник | Видалити дім разом із членствами й кодом → 204 |
| POST | `/api/v1/households/{householdId}/ownership-transfer` | власник | Передати власність (`newOwnerUserId`) |
| GET | `/api/v1/households/{householdId}/members[/{userId}]` | учасник | Учасники / один учасник |
| DELETE | `/api/v1/households/{householdId}/members/{userId}[?deleteHousehold=true]` | сам учасник або `MANAGE_MEMBERS` | Вийти з дому (свій `userId`) або видалити іншого учасника → 204; власник із прапорцем видаляє дім |
| PUT | `/api/v1/households/{householdId}/members/{userId}/permissions` | `MANAGE_MEMBERS` | Замінити набір прав (`permissions`) |
| POST | `/api/v1/households/{householdId}/invitation-code` | `INVITE_MEMBERS` | Згенерувати код; попередній код перестає діяти → 201 |
| GET / DELETE | `/api/v1/households/{householdId}/invitation-code` | `INVITE_MEMBERS` | Переглянути активний код / відкликати його |
| POST | `/api/v1/households/join` | зареєстрований користувач | Приєднатися за кодом (`code`) → 201 |
| GET | `/api/v1/households/{householdId}/statistics?from=…&to=…` | учасник | Статистика виконань за період: `from` включно, `to` виключно |

### MembershipPermission

| Право | Що дозволяє |
|---|---|
| `MANAGE_CHORES` | Керувати обов'язками дому: створювати, змінювати й видаляти |
| `CONFIRM_COMPLETIONS` | Підтверджувати виконання (перевіряється в `ChoreCompletionServiceImpl`) |
| `ASSIGN_PARTICIPANTS` | Додавати іншого мешканця до групи виконання обов'язку вручну |
| `INVITE_MEMBERS` | Створювати, переглядати й відкликати код запрошення |
| `MANAGE_MEMBERS` | Видаляти учасників і змінювати їхні права |

Власник завжди має всі п'ять прав: вони зберігаються в його `Membership` і змінити їх не можна. Новий
учасник, який приєднався за кодом, отримує лише `CONFIRM_COMPLETIONS`. Модуль `chore` перевіряє права
через `HouseholdClient` (`household/client`: `isMember`, `hasPermission`).

**Відхилення від вимоги.** Вимога перелічує п'ять прав, але не каже, які з них має новий мешканець.
Свідомо лишено один `CONFIRM_COMPLETIONS`: право підтверджувати виконання потрібне будь-якому мешканцю
одразу, а адміністративні права (`MANAGE_CHORES`, `ASSIGN_PARTICIPANTS`, `INVITE_MEMBERS`,
`MANAGE_MEMBERS`) видає власник або учасник із `MANAGE_MEMBERS`. Раніше ручне додавання до групи
виконання дозволяв `MANAGE_CHORES`; міграція `V11` додала `ASSIGN_PARTICIPANTS` усім, хто мав
`MANAGE_CHORES`, тому поведінка наявних учасників не змінилась.

### Бізнес-правила

| № | Правило |
|---|---|
| BR-H1 | У дому рівно один власник — поле `owner`. Власник завжди є учасником. Задати власника в тілі запиту не можна: власником стає творець. |
| BR-H2 | Створити дім або приєднатися до нього може лише зареєстрований `User` (`USER_NOT_FOUND`). |
| BR-H3 | Передати власність може лише власник (`NOT_HOUSEHOLD_OWNER`, 403) і лише іншому учаснику цього дому (`OWNERSHIP_TRANSFER_TO_SELF`, 400; `MEMBERSHIP_NOT_FOUND`, 404). Новий власник отримує всі права, колишній лишається учасником зі своїми правами. |
| BR-H4 | Власник не може просто вийти, поки в домі є інші учасники: або передача власності, або явне видалення дому параметром `?deleteHousehold=true` (`OWNER_MUST_TRANSFER_OWNERSHIP`, 409 без прапорця). Прапорець враховується лише для власника; для не-власника він ігнорується. |
| BR-H5 | Дім без власника не існує: якщо власник — останній учасник і виходить, дім видаляється разом із членствами та кодом запрошення. Власник може й явно видалити дім. |
| BR-H6 | Видаляти інших учасників може власник або учасник з `MANAGE_MEMBERS` (`ACCESS_DENIED`, 403). Власника видалити не можна (`CANNOT_REMOVE_OWNER`, 409). |
| BR-H7 | Змінювати права може власник або учасник з `MANAGE_MEMBERS`. Права власника незмінні (`OWNER_PERMISSIONS_IMMUTABLE`, 409); власні права змінювати не можна, щоб ніхто не розширив собі доступ (`SELF_PERMISSION_CHANGE_NOT_ALLOWED`, 409). Не власник видає й забирає лише ті права, які має сам (`PERMISSION_ESCALATION_NOT_ALLOWED`, 403). |
| BR-H8 | Код запрошення: 8 символів без схожих `0/O`, `1/I`, діє 7 днів і може використовуватися багато разів до завершення строку. У дому одночасно лише один активний код: новий заміняє попередній. Регістр і пробіли під час введення не важливі. |
| BR-H9 | Приєднання за кодом: код має існувати (`INVITATION_CODE_NOT_FOUND`, 404) і не бути простроченим (`INVITATION_CODE_EXPIRED`, 409); користувач ще не має бути учасником (`ALREADY_HOUSEHOLD_MEMBER`, 409). |
| BR-H10 | Дані дому та список учасників бачать лише учасники (`ACCESS_DENIED`, 403). |
| BR-U1 | Email користувача унікальний без урахування регістру та зберігається в нижньому регістрі (`EMAIL_ALREADY_TAKEN`, 409). |
| BR-U2 | Профіль (`displayName`, `email`) змінює сам користувач або адміністратор; чужий профіль без `ADMIN` — 403. Email є суб'єктом JWT, тому після зміни старий токен більше не приймається (користувача за старим email не знайдено → 401), і клієнт має увійти заново. |
| BR-U3 | Пароль змінює лише сам користувач (`POST /users/{userId}/password`). Старий пароль перевіряється тим самим `PasswordEncoder`; невірний — `INVALID_OLD_PASSWORD`, 409. Новий пароль має ті самі обмеження, що й при реєстрації (12–128 символів, `PasswordPolicy`; той самий мінімум перевіряється для облікового запису адміністратора з `orchestrate.admin.password`), і хешується тим самим Argon2id. Зміна пароля токени не відкликає: виданий access-токен діє до кінця строку, а refresh-токени — до виходу (`POST /api/v1/auth/logout`) або завершення строку. |
| BR-U4 | Видалення — анонімізація, не фізичне видалення: `displayName = "Видалений користувач"`, `email = deleted-<userId>@deleted.invalid`, хеш пароля очищується, `deleted_at` заповнюється. Історія виконань і обмінів лишається читабельною. Модуль `user` публікує `UserDeletionRequested`; модуль `household` синхронно прибирає користувача з домів: звичайний дім — вихід (з прибиранням у `chore` і `swap`), дім, де він єдиний учасник, — видаляється, дім, де він власник із іншими учасниками, — відмова `OWNER_MUST_TRANSFER_OWNERSHIP` (409) з повним відкатом. Видалений користувач не входить (`USER_NOT_FOUND` на вході) і не показується в `listUsers`, а повторне видалення дає 404. |
| BR-H11 | У ротацію обов'язку може ввійти лише учасник його дому (`NOT_HOUSEHOLD_MEMBER`, 409) — це доменне правило сервісу, а не лише `@PreAuthorize`. Коли учасник виходить або його видаляють, модуль `household` публікує `MemberRemovedFromHousehold`, а слухачі в тій самій транзакції прибирають його з `chore_participants`, `rotation_order` і `scheduled_swaps` та переводять його `PENDING`-запити на обмін у `REJECTED`. Помилка в слухачі відкочує видалення членства. Видалення всього дому подію не публікує. |
| BR-H12 | Користувач може належати щонайбільше до 50 домів (`HOUSEHOLD_LIMIT_REACHED`, 409): ліміт перевіряють створення дому й приєднання за кодом. Тому всі доми користувача вміщуються в claim `households` токена без обрізання. |

Вихід або видалення учасника — це одна транзакція: видалення членства і прибирання даних у модулях `chore` і `swap` через синхронні `@EventListener` на `MemberRemovedFromHousehold`. `HouseholdServiceImpl.createHousehold`, `transferOwnership`, `deleteHousehold` і `removeMember` позначені `@Transactional`, тому збій на другому кроці не лишає напівзбережених даних.

Порядок перевірок у `HouseholdServiceImpl`: дім існує (404) → поточний користувач є учасником (403) →
потрібне право чи роль власника (403) → бізнес-правило (400/409) → збереження.

### Збереження в БД

`User`, `Household`, `Membership` і `InvitationCode` зберігаються через JPA. Шар персистентності
побудований однаково в модулях `user`, `household`, `swap` і `chore`:

| Пакет | Що містить |
|---|---|
| `<module>/internal/repository` | лише порти: `UserRepository`, `HouseholdRepository`, `MembershipRepository`, `InvitationCodeRepository`, `SwapRequestRepository`, `ChoreRepository`, `ChoreCompletionRepository`, `ChoreParticipantRepository`, `RotationRepository`, `ScheduledSwapRepository` |
| `<module>/internal/persistence` | сутності, складені ключі, `SpringData*Repository` (Spring Data JPA), адаптери `Jpa*Repository` (package-private, `@Repository`) і MapStruct-мапери |

- Кожен метод адаптера виконується у власній транзакції: читання — `@Transactional(readOnly = true)`,
  записи — `@Transactional`.
- In-memory реалізацій немає: джерело даних завжди PostgreSQL, а `@Primary` не потрібен.
- Мапери — MapStruct (`componentModel = "spring"`, `unmappedTargetPolicy = ERROR`); нетривіальна
  збірка (ротація зі списком, прив'язка виконання до обов'язку, складені ключі) реалізована
  `default`-методами, а посилання на обов'язок надає адаптер через `getReferenceById`.
- `audit` і `aianalysis` портів не мають: там лише Spring Data-репозиторії
  `SpringDataAuditLogRepository` і `SpringDataImageAnalysisRepository`.

| Зв'язок | Мапінг |
|---|---|
| `Household` 1:N `Membership` | `@OneToMany(cascade = ALL, orphanRemoval = true)` / `@ManyToOne(LAZY)` + `@MapsId` |
| Права учасника | `@ElementCollection` → `membership_permissions` |
| `InvitationCode` 1:1 `Household` | односпрямований `@OneToOne(LAZY)`: зворотна сторона не може бути LAZY і давала б N+1 |
| `User` N:M `Household` | через `Membership` (`user_id`) |

- Пошук за конвенцією імен: `findByEmail`, `findAllByOrderByCreatedAtAsc`, `findByHouseholdId`, `deleteByHouseholdId`.
- `@Query` з `LEFT JOIN FETCH m.permissions`: учасники дому, членства користувача, одне членство — кожне читається одним SQL-запитом.
- Видалення учасника — через `orphanRemoval`; видалення дому каскадно прибирає членства й права, код — через `ON DELETE CASCADE`.
- Новий код запрошення замінює старий: старий видаляється з `flush()` до вставки, бо Hibernate виконує `INSERT` раніше за `DELETE`.

---

## Документація API: Swagger UI

REST API описано за стандартом OpenAPI 3 за підходом **code-first**: специфікацію автоматично генерує
[springdoc-openapi](https://springdoc.org/) із контролерів і DTO. Окремих файлів специфікації підтримувати не потрібно.

| Що | Адреса (за замовчуванням `localhost:8080`) |
|---|---|
| Swagger UI | `/swagger-ui/index.html` (також `/swagger-ui.html`) |
| Специфікація OpenAPI (JSON) | `/v3/api-docs` |

Без входу сторінки доступні в профілі `dev`; в інших профілях потрібен вхід у веб-інтерфейс.

Що задокументовано:

- **Контролери** — `@Tag` (група), `@Operation` (опис дії), `@ApiResponses` (усі можливі статус-коди разом зі
  стабільним полем `code` з `ProblemDetail`, напр. `409 SELF_CONFIRMATION_NOT_ALLOWED`).
- **Моделі даних** — `@Schema` з описом та **прикладом значення** (`example`) для кожного поля DTO, наприклад
  `UserCreateRequest`, `ChoreCreateRequest`, `CompletionResponse`. Обмеження Jakarta Validation (`@NotBlank`,
  `@Size`, ...) потрапляють у специфікацію автоматично.
- **Помилки** — єдина схема `ProblemDetail` (RFC 9457); її до кожної 4xx/5xx-відповіді додає `OperationCustomizer`
  з [`OpenApiConfiguration`](src/main/java/genius/project/orchestrate/common/openapi/OpenApiConfiguration.java).
- **Автентифікація** — JWT Bearer. Схема `bearerAuth` (`HTTP` + `bearer` + `JWT`) оголошена в
  `OpenApiConfiguration` і застосовується до всіх ендпоінтів, крім `POST /api/v1/auth/login` (позначений
  `@SecurityRequirements` без параметрів). У Swagger UI натисніть **Authorize**, вставте токен, отриманий
  від `POST /api/v1/auth/login` — і він підставлятиметься в усі запити
  (`springdoc.swagger-ui.persist-authorization=true` зберігає його між оновленнями сторінки).

Як спробувати: підніміть локальну базу (`docker compose -f docker-compose.dev.yml up -d`), запустіть
застосунок (`./gradlew bootRun --args='--spring.profiles.active=dev'`), створіть користувача через `POST /api/v1/users`
(приклад тіла вже підставлено зі схеми), потім отримайте токен через `POST /api/v1/auth/login`, скопіюйте
`accessToken` у **Authorize** і викликайте решту ендпоінтів.

Тест [`OpenApiDocumentationTest`](src/test/java/genius/project/orchestrate/common/openapi/OpenApiDocumentationTest.java)
перевіряє, що специфікація доступна, містить ключові ендпоінти, приклади моделей, схему `ProblemDetail` і схему
автентифікації.

## Автотести API: Postman і Newman

У каталозі [`postman/`](postman) лежить колекція для одного ключового інтеграційного сценарію та файл оточення:

| Файл | Призначення |
|---|---|
| [`postman/collection.json`](postman/collection.json) | Сценарій із перевірками (`pm.test`), JWT-автентифікація |
| [`postman/env.json`](postman/env.json) | Оточення: `baseUrl` (за замовчуванням `http://localhost:8080`) |

**Сценарій:** створення двох користувачів → логін кожного окремо (отримання `aliceToken` і `bobToken`) →
Alice створює домогосподарство і код запрошення → Bob приєднується за кодом → Alice створює обов'язок,
що потребує підтвердження → обоє приєднуються до його виконання → відповідальна Alice відмічає виконання
(`PENDING`) → підтвердити може лише інший учасник (Bob) → ротація переходить до Bob → перевірка, що без
токена запит дає 401 → прибирання.

Негативні кейси: `400 VALIDATION_FAILED` (невалідний email при реєстрації), `401 INVALID_CREDENTIALS`
(логін із невірним паролем), `409 ALREADY_HOUSEHOLD_MEMBER`, `409 SELF_CONFIRMATION_NOT_ALLOWED`,
`401` без токена. Після кожного запиту колекція також перевіряє наявність заголовка `X-Trace-Id`
(його додає `TraceIdFilter`) і час відповіді. Колекція сама генерує унікальні email (змінна `runId`),
тож її можна запускати багаторазово.

Запуск у консолі (потрібен Node.js; застосунок має працювати):

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'   # термінал 1
cd postman
npx newman run collection.json -e env.json   # термінал 2
```

Код завершення Newman — `1`, якщо провалено хоча б одну перевірку, тож команду можна використовувати в CI.
Корисні прапорці: `--bail` (зупинитись на першій помилці), `--reporters cli,junit`
(`--reporter-junit-export ./newman-report.xml`).

## Обробка помилок

Усі відповіді про помилки мають формат `ProblemDetail`; код помилки — у полі `code`.

| Ситуація | Виняток | `code` | HTTP |
|---|---|---|:-:|
| Недозволений перехід `ConfirmationStatus` | `InvalidConfirmationStatusException` | `INVALID_CONFIRMATION_STATUS` | 409 |
| Недозволений перехід `SwapRequestStatus` | `InvalidSwapRequestStatusException` | `INVALID_SWAP_REQUEST_STATUS` | 409 |
| Підтверджувач збігається з виконавцем | `SelfConfirmationNotAllowedException` | `SELF_CONFIRMATION_NOT_ALLOWED` | 409 |
| Запис виконання не знайдено (або він належить іншому обов'язку) | `ResourceNotFoundException` | `COMPLETION_NOT_FOUND` | 404 |
| У циклі вже є виконання, яке не відхилено | `CompletionAlreadyExistsForCycleException` | `COMPLETION_ALREADY_EXISTS_FOR_CYCLE` | 409 |
| Немає активних учасників — відмічати виконання нікому | `NoActiveAssignmentException` | `NO_ACTIVE_ASSIGNMENT` | 409 |
| Відмічає не поточний відповідальний | `NotCurrentResponsibleException` | `NOT_CURRENT_RESPONSIBLE` | 409 |
| Виконання вже підтверджене або відхилене | `CompletionNotDeletableException` | `COMPLETION_NOT_DELETABLE` | 409 |
| Видаляє не виконавець і без права `MANAGE_CHORES` | `CompletionDeletionForbiddenException` | `COMPLETION_DELETE_FORBIDDEN` | 403 |
| Користувач уже в групі виконання | `AlreadyParticipantException` | `ALREADY_PARTICIPANT` | 409 |
| Підтверджувач не є учасником дому обов'язку | `ConfirmerNotHouseholdMemberException` | `CONFIRMER_NOT_HOUSEHOLD_MEMBER` | 409 |
| Підтверджувач не має права `CONFIRM_COMPLETIONS` | `ConfirmerLacksPermissionException` | `CONFIRMER_LACKS_PERMISSION` | 409 |
| Користувач не є учасником дому обов'язку | `ParticipantNotInHouseholdException` | `NOT_HOUSEHOLD_MEMBER` | 409 |
| Відповідає не отримувач запиту | `NotSwapRequestReceiverException` | `NOT_SWAP_REQUEST_RECEIVER` | 403 |
| Запит на обмін не знайдено | `ResourceNotFoundException` | `SWAP_REQUEST_NOT_FOUND` | 404 |
| Дубль запиту `PENDING` | `DuplicateSwapRequestException` | `SWAP_REQUEST_ALREADY_EXISTS` | 409 |
| Ініціатор = отримувач | `InvalidSwapRequestRecipientException` | `INVALID_SWAP_REQUEST_RECIPIENT` | 400 |
| Хтось із сторін не є учасником обов'язку | `NotChoreParticipantException` | `NOT_CHORE_PARTICIPANT` | 409 |
| Той самий користувач в обміні | `SameUserSwapException` | `SAME_USER_SWAP` | 400 |
| Користувач не в ротації | `UserNotInRotationException` | `USER_NOT_IN_ROTATION` | 400 |
| Немає / минулий / занадто далекий `cycleNumber` | `chore/InvalidCycleNumberException` | `MISSING_CYCLE_NUMBER` / `CYCLE_IN_PAST` / `CYCLE_TOO_FAR` | 400 |
| Непідтримуваний `SwapType` | `UnsupportedSwapTypeException` | `UNSUPPORTED_SWAP_TYPE` | 409 |
| Тимчасовий обмін конфліктує з уже прийнятим обміном свого циклу | `SwapConflictsWithScheduledSwapException` | `SWAP_CONFLICTS_WITH_SCHEDULED_SWAP` | 409 |
| Постійний обмін блокує непідтверджене виконання поточного циклу | `SwapBlockedByPendingCompletionException` | `SWAP_BLOCKED_BY_PENDING_COMPLETION` | 409 |
| Тимчасовий обмін нічого не змінить у своєму циклі | `SwapHasNoEffectInCycleException` | `SWAP_HAS_NO_EFFECT_IN_CYCLE` | 409 |
| Змінює або видаляє не ініціатор | `NotSwapRequestInitiatorException` | `NOT_SWAP_REQUEST_INITIATOR` | 403 |
| Спроба змінити чи видалити незмінний запит | `SwapRequestNotEditableException` | `SWAP_REQUEST_NOT_EDITABLE` | 409 |
| Невірні крещеншели на `/api/v1/auth/login` | `AuthenticationException` | `INVALID_CREDENTIALS` | 401 |
| Дані вже змінено іншим запитом (`@Version`) | `OptimisticLockingFailureException` | `CONCURRENT_MODIFICATION` | 409 |

Одночасна зміна того самого об'єкта (розкладу ротації, запиту на обмін або факту виконання)
відхиляється оптимістичним блокуванням: транзакція відкочується, клієнт отримує 409
`CONCURRENT_MODIFICATION` без внутрішніх деталей, а вебсторінка — сторінку 409 із проханням
оновити сторінку. Автоматичних повторів немає: рішення про повтор ухвалює клієнт.

Приклад відповіді на недозволений перехід:

```http
HTTP/1.1 409
Content-Type: application/problem+json

{
  "type": "https://orchestrate.example.com/problems/invalid-state-transition",
  "title": "Invalid state transition",
  "status": 409,
  "detail": "Illegal state transition for swap request '3f2b…' from ACCEPTED to REJECTED",
  "instance": "/api/v1/households/3fa85f64-5717-4562-b3fc-2c963f66afa6/chores/11111111-1111-1111-1111-111111111111/swap-requests/3f2b…",
  "timestamp": "…",
  "code": "INVALID_SWAP_REQUEST_STATUS"
}
```

### Порядок перевірок у сервісі

Порядок важливий: автомат перевіряється **після** пошуку та перевірки прав і **до** збереження й побічних ефектів.

`ChoreCompletionService.decideConfirmation`:

1. Обов'язок існує (`404`).
2. Запис виконання існує й належить цьому обов'язку (`404`).
3. **Перехід дозволений — `canTransitionTo` (`409`).**
4. Підтверджувач ≠ виконавець (`409`).
5. Збереження нового статусу.
6. Якщо `approved` — ротація на наступного учасника.

`SwapRequestService.respondToSwapRequest`:

1. Запит існує (`404`).
2. Запит належить цьому обов'язку (`404`).
3. Поточний користувач — отримувач (`403`).
4. **Перехід дозволений — `canTransitionTo` (`409`).**
5. Збереження нового статусу.
6. Якщо `ACCEPTED` — публікація `TurnSwapRequestedEvent`; синхронний слухач модуля `chore` змінює
   порядок ротації в тій самій транзакції, тож збій `swap` відкочує і зміну статусу.

---

## Межі модулів

Застосунок — модульний моноліт на Spring Modulith: дев'ять модулів під `genius.project.orchestrate`.
Дозволені залежності записані в `package-info.java` кореня кожного модуля
(`@ApplicationModule(allowedDependencies = ...)`), тож нова залежність, якої немає в списку,
ламає `ModularityTests`.

| Модуль | Може залежати від |
|---|---|
| `common` | нічого |
| `audit` | `common::exception` |
| `user` | `audit`, `common::exception` |
| `identity` | `user`, `user::client`, `audit`, `common::exception` |
| `household` | `identity`, `user`, `user::client`, `audit`, `common` |
| `chore` | `household`, `household::client`, `identity`, `user`, `user::client`, `audit`, `common` |
| `swap` | `chore`, `chore::client`, `household`, `identity`, `user`, `user::client`, `audit`, `common` |
| `notification` | `chore` |
| `aianalysis` | `household`, `identity`, `common` |

Правила:

- Корінь модуля — його публічне API: сервіси, події, перерахування. Підпакет `client` — вузький контракт для інших модулів, `internal` — реалізація.
- REST-контролери лежать у підпакеті `rest`, сторінки Thymeleaf — у `web`. Інші модулі на ці пакети не залежать, а самі адаптери не звертаються до `internal` свого модуля; це перевіряє `ModularityTests` (ArchUnit).
- Публічні пакети оголошуються через `package-info.java` з `@NamedInterface`: `client` у `user`, `household`, `chore`; `exception` і `web` у `common`.
- `audit` не залежить від `identity`: поточного користувача він отримує через `AuditActorProvider`, який реалізує `identity`. Тому `@AuditAction` можна ставити в будь-якому модулі.
- Права в токен додаються лише через `identity.TokenClaimsContributor`; перевірки доступу до дому — через анотації `RequireMember`, `RequirePermission`, `RequirePermissionOrSelf` з `household`, а не через буквальне посилання на бін у `@PreAuthorize`.
- Подію, яку модуль публікує про власний факт, оголошує цей модуль (`household.MemberRemovedFromHousehold`). Подію-команду для модуля, від якого публікатор залежить, оголошує той нижчий модуль (`chore.TurnSwapRequestedEvent`: `swap` залежить від `chore`, зворотний напрямок дав би цикл).
- Винятки, що належать одному модулю, лежать у ньому (`chore.InvalidCycleNumberException`); у `common` — лише те, що потрібне всім.

---

## Де що лежить у коді

Шляхи наведено відносно `src/main/java/genius/project/orchestrate/`.

| Що | Де |
|---|---|
| `ConfirmationStatus` і `canTransitionTo` | `chore/ConfirmationStatus.java` |
| Guard для `ConfirmationStatus` | `chore/internal/service/ChoreCompletionServiceImpl.java` → `decideConfirmation` |
| Виняток `InvalidConfirmationStatusException` | `chore/exception/InvalidConfirmationStatusException.java` |
| `SwapRequestStatus` і `canTransitionTo` | `swap/SwapRequestStatus.java` |
| Guard для `SwapRequestStatus` | `swap/internal/SwapRequestServiceImpl.java` → `respondToSwapRequest` |
| Виняток `InvalidSwapRequestStatusException` | `swap/exception/InvalidSwapRequestStatusException.java` |
| Спільна база `InvalidStateTransitionException` | `common/exception/InvalidStateTransitionException.java` |
| Відображення в HTTP 409 | `common/exception/GlobalExceptionHandler.java` → `handleInvalidStateTransition` |
| `SwapStrategy` + реалізації | `chore/internal/service/strategy/` |
| Збір стратегій без `@Qualifier` | `RotationServiceImpl` конструктор (`List<SwapStrategy>`) |
| `RotationSchedule.swapParticipants` | `chore/internal/domain/RotationSchedule.java` |
| Асинхронність, планування, `Clock`, кеш | `common/config/` |
| Експорт і очищення журналу аудиту (Spring Batch) | `audit/internal/AuditExportJobConfiguration.java` |
| Імпорт обов'язків із CSV (Spring Batch) | `chore/internal/imports/` |
| Слухач події обміну (синхронний, змінює ротацію) | `chore/internal/TurnSwapRequestedEventListener` (`@EventListener`) |
| Сповіщення про обмін (асинхронне, після коміту) | `notification/internal/ChoreNotificationListener` (`@ApplicationModuleListener`) |
| JWT-генерація | `identity/JwtService.java` |
| JWT-валідація | `identity/JwtValidatorService.java` |
| JWT-фільтр | `identity/internal/JwtAuthenticationFilter.java` (не `@Component`; інстанціюється в `SecurityFilterChain`) |
| Логін-ендпоінт | `identity/rest/AuthController.java` + `identity/dto/{LoginRequest, AuthResponse}.java` |
| Провайдер поточного користувача | `identity/internal/SecurityContextCurrentUserProvider.java` |
| `AuthenticationManager` | `identity/internal/AuthenticationManagerConfig.java` |
| Помилка логіну в `ProblemDetail` | `common/exception/GlobalExceptionHandler.java` → `handleAuthentication` |
| API журналу аудиту (`AuditLogService`, `AuditRecord`) | `audit/` |
| `AuditLogEntity`, `SpringDataAuditLogRepository` (Spring Data JPA), `AuditLogWriter` (`REQUIRES_NEW`) | `audit/internal/` |
| Збереження аудиту без підміни винятку бізнес-методу | `audit/internal/JpaAuditLogService.java` |

Реалізація `canTransitionTo` (на прикладі `SwapRequestStatus`):

```java
public boolean canTransitionTo(SwapRequestStatus next) {
    return switch (this) {
        case PENDING -> next == ACCEPTED || next == REJECTED;
        case ACCEPTED, REJECTED -> false;
    };
}
```

Guard у сервісі:

```text
SwapRequestStatus currentStatus = existing.status();
SwapRequestStatus targetStatus = request.status();
if (!currentStatus.canTransitionTo(targetStatus)) {
    throw new InvalidSwapRequestStatusException(requestId, currentStatus, targetStatus);
}
// лише тепер — збереження та побічні ефекти
```

---

## Тести

Шляхи наведено відносно `src/test/java/genius/project/orchestrate/`.

Тести поділені на три категорії за тим, що вони реально використовують; категорія позначається тегом
на анотації (`support/IntegrationTest` — `integration`, `support/E2ETest` — `e2e`), а не на кожному класі.

| Категорія | Що використовує | Задача Gradle |
|---|---|---|
| Юніт | Лише JUnit і Mockito, без Spring-контексту, Docker не потрібен. Зрізи `@WebMvcTest` також належать сюди | `./gradlew unitTest` |
| Інтеграційна | Повний Spring-контекст і справжній PostgreSQL у Testcontainers | `./gradlew integrationTest` |
| Наскрізна | Справжній браузер (Playwright) проти запущеного застосунку і PostgreSQL | `./gradlew e2eTest` |

### Покриття тестами

Покриття збирає JaCoCo 0.8.16 з усіх тестових задач (`test`, `unitTest`, `integrationTest`, `e2eTest`): дані пишуться в `build/jacoco/*.exec` і в такий самий каталог стартера, а звіт читає всі `*.exec`, тому його можна будувати після будь-якої категорії.

```
./gradlew test jacocoTestReport          # звіт кореневого модуля
./gradlew jacocoAggregatedReport         # корінь + стартер в одному звіті; спершу виконує тести обох
```

- HTML: `build/reports/jacoco/test/html/index.html`, XML: `build/reports/jacoco/test/jacocoTestReport.xml`;
- стартер: `orchestrate-notification-starter/build/reports/jacoco/test/…`;
- агрегат: `build/reports/jacoco/aggregated/…`.

Зі звіту виключені лише згенеровані MapStruct-класи (`*MapperImpl`) і головний клас застосунку `OrchestrateApplication`. Порогів покриття (quality gate) немає: звіт інформаційний. Покриття збирається окремим викликом — `check` і CI його не будують.

`./gradlew test` запускає всі три категорії разом, кожен тест рівно один раз; `check` залежить лише від
`test`, тому категорії не дублюють прогін.

Юніт-тести (без Spring-контексту) Docker не потребують. Тести з контекстом і базою — інтеграційні:
вони піднімають PostgreSQL 17 у Testcontainers через `TestcontainersConfiguration`, тому для них
потрібен запущений Docker. Спільного статичного контейнера немає: кожна конфігурація контексту
отримує власну базу.

| Тест | Що перевіряє |
|---|---|
| `chore/ConfirmationStatusTest` | Усі 16 пар `ConfirmationStatus × ConfirmationStatus` збігаються з матрицею вище; матриця охоплює всі значення enum'а; перехід у `null` заборонений |
| `swap/SwapRequestStatusTest` | Те саме для 9 пар `SwapRequestStatus × SwapRequestStatus` |
| `chore/internal/service/ChoreCompletionServiceImplTest` → `DecideConfirmation` | Guard у сервісі: `CONFIRMED`, `REJECTED`, `NOT_REQUIRED` не можна розглянути повторно; після відмови нічого не зберігається і ротація не рухається |
| `swap/internal/SwapRequestServiceImplTest` → `RespondToSwapRequest` | Guard у сервісі: з кінцевих станів і з `PENDING` у `PENDING` — виняток; подія не публікується |
| `chore/rest/ChoreCompletionControllerTest`, `swap/rest/SwapRequestControllerTest` | Недозволений перехід повертає `409` і `code` у `ProblemDetail` |
| `chore/internal/service/strategy/PermanentSwapStrategyTest` | PERMANENT: swap двох, індекс не змінюється, тож відповідальність одразу переходить до іншого з пари; same-user / not-in-group |
| `chore/internal/service/strategy/TemporarySwapStrategyTest` | TEMPORARY: ScheduleForCycle, MISSING_CYCLE_NUMBER, CYCLE_IN_PAST, same-user, not-in-group |
| `chore/internal/service/RotationServiceImplTest` | Делегування стратегіям, apply ScheduledSwap при `advance` |
| `swap/rest/SwapRequestControllerTest` | CRUD-ендпоінти, `summary`, фільтр за статусом, 400/403/404/409 |
| `user/internal/persistence/UserPersistenceTest` | Мапінг `users`, оновлення, сортування, унікальність email у БД і в сервісі |
| `user/internal/security/PasswordEncoderConfigTest` | Argon2id: формат PHC, перевірка пароля, унікальна сіль |
| `user/internal/security/JpaUserDetailsServiceTest` | Завантаження за email, нормалізація, `UsernameNotFoundException`, вимкнені акаунти |
| `user/internal/security/UserAuthenticationIntegrationTest` | Реєстрація → завантаження з БД → перевірка Argon2id-хеша |
| `user/internal/security/DevUserSeeder*Test` | Тестові користувачі профілю `dev`: створення, ідемпотентність, вхід за паролем |
| `user/UserPrincipalTest` | `UserDetails`: логін = email, роль `ROLE_USER`, акаунт без пароля вимкнений, `toString` без хеша |
| `household/internal/persistence/HouseholdPersistenceTest` | Один SQL-запит на учасників / членства користувача / одне членство; каскад і `orphanRemoval`; заміна коду запрошення; FK на `users` |
| `household/internal/HouseholdServiceIntegrationTest` | Повний сценарій `HouseholdService` на реальній БД: код → приєднання → передача власності → вихід → видалення дому |
| `identity/JwtServiceTest` | Генерація токена: три частини JWT, subject, ролі, TTL, `WeakKeyException` на короткому секреті |
| `identity/JwtValidatorServiceTest` | Валідація: свіжий токен, чужий subject, прострочений, підроблений підпис, malformed |
| `identity/dto/LoginRequestTest` | `toString()` маскує пароль |
| `identity/dto/AuthResponseTest` | `AuthResponse.of(...)` підставляє `tokenType = Bearer` |
| `identity/rest/AuthControllerTest` | 200 з токеном, 401 на невірні крещеншели, 400 на валідації, 400 на невідоме поле |
| `identity/internal/JwtAuthenticationFilterTest` | Без заголовка, не-Bearer, валідний токен, підроблений, невідомий користувач, вже автентифікований |
| `identity/internal/SecurityContextCurrentUserProviderTest` | UUID з principal, обидва шляхи помилки |
| `identity/internal/AuthenticationManagerConfigTest` | Правильний і неправильний пароль |
| `audit/internal/AuditLogPersistenceTest` | Усі колонки `audit_log`; запис аудиту переживає відкат транзакції при `ValidationException` і `BusinessRuleViolationException`; збій запису не кидає винятку; обрізання довгих аргументів |
| `integration/SwapAcceptanceIntegrationTest` | Прийняття обміну змінює порядок ротації синхронно (перевірка одразу після відповіді API); збій `swap` лишає запит `PENDING`, порядок незмінний і сповіщення не надсилається; успішне прийняття надсилає сповіщення; помилка надсилання не скасовує прийняття |
| `integration/OptimisticLockingIntegrationTest` | Застаріла версія розкладу ротації, запиту на обмін і факту виконання дає `OptimisticLockingFailureException`; зміна лише порядку ротації збільшує `version` і не чіпає індекс та цикл |
| `integration/ConcurrentModificationIntegrationTest` | Два одночасні прийняття одного обміну (спільний `CyclicBarrier`) — успішне одне, порядок змінено один раз; два одночасні підтвердження одного виконання — ротація просувається один раз |
| `integration/IntegrityConstraintsIntegrationTest` | Кожне нове CHECK-обмеження `V7` відхиляє некоректний рядок; перейменоване `chk_users_role` далі чинне |
| `integration/CompletionCycleIntegrationTest` | Повторна відмітка в тому самому циклі → 409 `COMPLETION_ALREADY_EXISTS_FOR_CYCLE`; після `REJECTED` і в новому циклі відмітка успішна; дві одночасні відмітки лишають один рядок; підтвердження зі старішого циклу не просуває ротацію; старі рядки з `cycle_number = NULL` не порушують індекс |
| `integration/SwapRequestCreatedAtMigrationTest` | Окремий контейнер: значення `swap_requests.created_at`, записане до `V9`, після міграції позначає той самий момент UTC навіть за сесії не в UTC; тип колонки — `TIMESTAMP WITH TIME ZONE` |
| `integration/EntityEqualityTest` | Дві нові сутності без ідентифікатора не рівні; сутність лишається в `HashSet` після присвоєння `id`; проксі Hibernate дорівнює завантаженій сутності й має той самий `hashCode`; сутності зі складеним ключем рівні за ключем |

Матриці в тестах і в цьому файлі мають збігатися: якщо змінюєте одну — змінюйте й іншу.

---

## Інтеграційні тести: зовнішні HTTP-сервіси та WireMock

**WireMock у проєкті не застосовується — пункт 2.2 завдання лекції 8 неактуальний.**

Orchestrate не викликає зовнішніх HTTP-сервісів у своїх бізнес-сценаріях: усі модулі
(`user`, `household`, `chore`, `swap`) працюють лише з власною БД і спілкуються між собою
через інтерфейси `*Client` та події Spring Modulith, а не через HTTP.

Єдиний вихідний HTTP — webhook-канал спільного стартера сповіщень
(`WebhookNotificationSender`, `orchestrate.notification.channel=webhook`). Він:

- вмикається лише в профілі `prod`; у тестах діє канал `log` за замовчуванням,
  тому інтеграційні й end-to-end тести жодних HTTP-запитів назовні не роблять;
- уже перевіряється на рівні запиту (URL, метод, `Content-Type`, JSON) тестом
  `WebhookNotificationSenderTest` через `MockRestServiceServer`, а вибір каналу —
  `NotificationAutoConfigurationTest` і `ProdProfileNotificationTest`.

Якщо в майбутньому з'явиться інтеграція з реальним зовнішнім сервісом (платіжний,
push-провайдер тощо), для неї слід додати `wiremock-standalone` зі scope `test`,
стаб як бін `WireMockServer` + `DynamicPropertyRegistrar` у `@TestConfiguration`
(без `@MockitoBean` і `@DynamicPropertySource`, щоб не ламати кеш контекстів) і тести
помилок 5xx та тайм-аутів.

---

## Як змінювати автомат

1. Додайте значення в enum — проєкт не скомпілюється, доки `switch` у `canTransitionTo` не оновлено.
2. Опишіть у `canTransitionTo`, куди можна перейти з нового стану і які стани ведуть у нього.
3. Оновіть матрицю й діаграму в цьому файлі та матрицю `ALLOWED` у відповідному `*StatusTest`.
4. Якщо змінилися побічні ефекти переходу — оновіть таблицю «Як виникають статуси» і порядок перевірок у сервісі.

Щоб додати нову стратегію обміну:

1. Додайте значення в `SwapType`.
2. Реалізуйте `SwapStrategy` як `@Component` з `getSwapType()` і `execute(...)`.
3. Оновіть цей README (таблиця стратегій, бізнес-правила, тести).
4. Spring підхопить нову стратегію через `List<SwapStrategy>` — змін у `RotationServiceImpl` не потрібно.

---

## Облікові записи та паролі

Користувачі зберігаються з паролем, Spring Security вміє їх завантажувати через `JpaUserDetailsService`.
Ланцюг фільтрів і `SecurityFilterChain` — окрема задача; JWT-частина реалізована й готова до підключення.

| Що | Де |
|---|---|
| Логін | email (нормалізується: `trim` + нижній регістр) |
| Реєстрація | `POST /api/v1/users` з `password` (12–128 символів); у відповідь пароль і хеш не повертаються |
| Зберігання | `users.password_hash` — Argon2id у форматі PHC (`$argon2id$v=19$m=16384,t=3,p=1$…`), міграція `V2` |
| Кодувальник | `user/internal/security/PasswordEncoderConfig` — `Argon2PasswordEncoder` (сіль 16 Б, хеш 32 Б, 16 МіБ, 3 ітерації) |
| Користувач для Security | `user/UserPrincipal` (`UserDetails`): `getId()`, `getUsername()` = email, authority `ROLE_USER` |
| Завантаження | `user/internal/security/JpaUserDetailsService` → `UsernameNotFoundException` для невідомого логіна |
| Акаунт без пароля | `password_hash IS NULL` → `isEnabled() == false`, увійти неможливо |

### Автентифікація за JWT

| Що | Де |
|---|---|
| Логін | `POST /api/v1/auth/login` з тілом `{"username": "<email>", "password": "<password>"}` |
| Відповідь | `{"accessToken": "<JWT>", "tokenType": "Bearer", "expiresIn": <секунди>, "refreshToken": "<рядок>", "refreshExpiresIn": <секунди>}` |
| Оновлення | `POST /api/v1/auth/refresh` з тілом `{"refreshToken": "..."}` → нова пара токенів; пред'явлений refresh-токен відкликається |
| Вихід | `POST /api/v1/auth/logout` з тілом `{"refreshToken": "..."}` → 204; токен доступу діє до кінця свого строку |
| Захист запитів | Заголовок `Authorization: Bearer <token>` |
| Час життя токена | `security.jwt.expiration-minutes` (за замовчуванням 5 хв) |
| Час життя refresh-токена | `security.jwt.refresh-expiration-days` (за замовчуванням 14 днів) |
| Секрет підпису | `security.jwt.secret` (≥32 байти; обов'язковий через `ORCHESTRATE_JWT_SECRET` поза профілем `dev`, без нього застосунок не стартує) |
| Фільтр | `identity/internal/JwtAuthenticationFilter` — `OncePerRequestFilter`, **не** `@Component`; інстанціюється в `SecurityFilterChain` через `new JwtAuthenticationFilter(...)` |
| Провайдер користувача | `identity/internal/SecurityContextCurrentUserProvider` — читає UUID з токена в `SecurityContextHolder` |
| `AuthenticationManager` | `identity/internal/AuthenticationManagerConfig` — `ProviderManager` + `DaoAuthenticationProvider` |
| JWT-генерація | `identity/JwtService` — `Jwts.builder()`, HMAC-SHA, `iss` (`security.jwt.issuer`, за замовчуванням `orchestrate`), claims `uid`, `name`, `roles` |
| JWT-валідація | `identity/JwtValidatorService` — `Jwts.parser().verifyWith(signingKey).requireIssuer(issuer).build().parseSignedClaims(token)`; токен без `iss` чи з чужим `iss` відхиляється (401 `INVALID_TOKEN`) |
| Помилка логіну | `AuthenticationException` → `GlobalExceptionHandler.handleAuthentication` → 401 `INVALID_CREDENTIALS` |
| Помилка оновлення | невідомий, прострочений чи відкликаний refresh-токен → 401 `INVALID_REFRESH_TOKEN` |

Refresh-токени (`identity/internal/RefreshTokenService`) — випадкові 32 байти; у таблиці
`refresh_tokens` (міграція `V14`) зберігається лише SHA-256. Кожне оновлення відкликає
пред'явлений токен і видає новий. Якщо вже відкликаний токен пред'явлено знову, його скопіював
хтось інший: відкликаються всі refresh-токени користувача. Оновлення не проходить для видаленого
чи вимкненого користувача, а видалення користувача відкликає його токени. Новий токен доступу
збирає права в домах наново, тож дім, створений чи доданий після входу, потрапляє в нього.

Потік: `POST /auth/login` → `JwtService.generateToken()` → клієнт зберігає токен →
наступні запити з `Authorization: Bearer ...` → `JwtAuthenticationFilter` валідує і кладе
`Authentication` у `SecurityContextHolder` → `SecurityContextCurrentUserProvider` повертає UUID →
сервіси (`HouseholdServiceImpl`, `ChoreLifecycleServiceImpl`, `SwapRequestServiceImpl` — усі пакетно-приватні, ...) виконують
дії від імені цього користувача.

**Чому одна роль `ROLE_USER`.** Адміністративні права в Orchestrate діють на рівні дому
(`MembershipPermission` у `Membership`), тому їх не можна покласти в authorities облікового запису.
Права конкретного дому перевіряються через `HouseholdClient.hasPermission(householdId, userId, permission)`.

**Паролі й логи.** Відкритий пароль не зберігається і не логується: `UserCreateRequest.toString()` маскує
його, `UserCredentials` і `UserPrincipal` не друкують хеш, `SensitiveDataMaskingConverter` маскує JWT
(`***JWT***`) і email (`***EMAIL***`) у тексті повідомлення, а `SensitiveDataMaskingThrowableConverter`
(`%maskedEx` у шаблоні `logback-spring.xml`) — у повідомленнях винятків і їхніх причин у стеку.
Коди запрошення не потрапляють у текст винятків `INVITATION_CODE_NOT_FOUND` і `INVITATION_CODE_EXPIRED`.

### Тестові користувачі (профіль `dev`)

Запуск: `./gradlew bootRun --args='--spring.profiles.active=dev'`. Пароль для всіх — `dev-password-123`
(можна змінити властивістю `orchestrate.dev-seed.password`). Сидер ідемпотентний; у логу видно приклад
збереженого хеша.

| Користувач | Email | Ідентифікатор | Призначення |
|---|---|---|---|
| Dev Owner | `dev.owner@orchestrate.test` | `00000000-0000-0000-0000-0000000000d1` | створює дім і стає власником |
| Dev Admin | `dev.admin@orchestrate.test` | `00000000-0000-0000-0000-0000000000d2` | приєднується за кодом, отримує частину прав |
| Dev Resident | `dev.resident@orchestrate.test` | `00000000-0000-0000-0000-0000000000d3` | приєднується за кодом, права за замовчуванням |

Ролі в домі виставляються через API: `POST /api/v1/households` від імені власника (з JWT-токеном,
отриманим від `POST /api/v1/auth/login` з відповідним email і паролем), `POST /api/v1/households/join`
за кодом запрошення, потім права адміна через ендпоінт оновлення прав учасника (див. таблицю API вище).

---

## Відомі обмеження

- **Household: N+1 у `GET /api/v1/users/{userId}/households`.** `listHouseholdsOfUser` читає членства одним
  запитом, але кожен дім — окремим `findById`. Виправлення потребує зміни `HouseholdServiceImpl`.
- **Household: сервіс без `@Transactional`.** Кожен виклик JPA-репозиторію йде в окремій транзакції, тож
  багатокрокові операції (створення дому + членство власника, передача власності) не атомарні.
- **Household: немає атомарності багатокрокових змін.** Передача власності, вихід останнього учасника
  та перевірка унікальності email чи коду запрошення виконуються кількома окремими зверненнями до
  JPA-репозиторіїв у різних транзакціях. Закривається `@Transactional` на методах `HouseholdServiceImpl`
  (окрема задача; у цій серії змін транзакції додано лише сервісам `chore`).
- **Право підтверджувати.** За специфікацією підтверджувач має мати відповідне право
  (`MembershipPermission.CONFIRM_COMPLETIONS`). Наразі перевіряється лише правило
  «підтверджувач ≠ виконавець» (BR-C4); перевірка прав через `HouseholdClient` — окрема задача.
- **Сповіщення про обмін може загубитися.** Зміна порядку ротації виконується синхронно в транзакції
  прийняття (`@EventListener`), а сповіщення — асинхронно після коміту
  (`ChoreNotificationListener`, `@ApplicationModuleListener`). Якщо застосунок зупиниться між комітом і
  надсиланням, сповіщення не буде: реєстр публікацій подій Spring Modulith свідомо не підключено.
  Це прийнятне обмеження, бо сповіщення — побічна дія, а не частина бізнес-результату.

---

## Спільний стартер сповіщень і профілі dev/prod

Модуль [`orchestrate-notification-starter`](orchestrate-notification-starter) — окремий Gradle-підпроєкт
у репозиторії команди. Він дає всім модулям **єдиний формат сповіщень** і підключається до застосунку
однією залежністю `implementation(project(":orchestrate-notification-starter"))` — далі все робить
автоконфігурація (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`).

### Що надає стартер

| Тип | Призначення |
|---|---|
| `Notification` | Єдиний формат: `source`, `topic`, `message`, `details`, `occurredAt` |
| `NotificationPublisher` | Точка входу для модулів: `publish(topic, message, details)` |
| `NotificationSender` | Канал доставки; застосунок може оголосити власний бін — стартер відступить |
| `LoggingNotificationSender` | Канал `log` — пише сповіщення в лог |
| `WebhookNotificationSender` | Канал `webhook` — `POST` JSON на зовнішній URL (`RestClient`) |
| `NoOpNotificationSender` | Сповіщення вимкнені, виклики `publish` нічого не надсилають |

У застосунку стартер використовує модуль `notification`: `ChoreNotificationListener` слухає
`TurnSwapRequestedEvent` і публікує сповіщення з темою `chore.turn-swap-requested`.

### Налаштування (`orchestrate.notification.*`)

| Властивість | За замовчуванням | Опис |
|---|---|---|
| `enabled` | `true` | `false` → `NoOpNotificationSender` |
| `channel` | `log` | `log` або `webhook` |
| `source` | `orchestrate` | Значення поля `source` у сповіщенні |
| `include-details` | `true` | Чи писати `details` у лог (канал `log`) |
| `webhook.url` | — | Обов'язковий для `webhook`; без нього контекст не стартує (fail fast) |
| `webhook.timeout` | `5s` | Таймаут з'єднання та читання |

### Ієрархія налаштувань

Кожен наступний рівень перевизначає попередній:

1. значення за замовчуванням у `NotificationProperties` (стартер);
2. `application.properties` — спільна база для всіх середовищ;
3. `application-dev.properties` / `application-prod.properties` — профіль середовища;
4. змінні оточення та аргументи командного рядка.

| | `dev` | `prod` |
|---|---|---|
| Канал сповіщень | `log`, з `details` | `webhook`, URL з `ORCHESTRATE_NOTIFICATION_WEBHOOK_URL` |
| `source` | `orchestrate-dev` | `orchestrate-prod` |
| База даних | PostgreSQL 17 на `localhost:5432` (`docker-compose.dev.yml`) | PostgreSQL 17 з `ORCHESTRATE_DB_URL` / `_USERNAME` / `_PASSWORD` |
| SQL у логах | так (з бази) | ні |
| Swagger UI | так (з бази) | вимкнено |
| JWT-секрет | dev-only значення з `application-dev.properties` | обов'язковий з `ORCHESTRATE_JWT_SECRET` (як і без профілю) |

Єдина СУБД у всіх середовищах — PostgreSQL 17. Локальну базу для `dev` піднімає окремий
compose-файл; він працює без `.env`, бо всі значення задані в ньому самому й збігаються зі
значеннями за замовчуванням у `application.properties`:

```bash
# підняти локальну базу
docker compose -f docker-compose.dev.yml up -d
# запустити застосунок у профілі dev (Flyway застосує міграції до порожньої бази)
./gradlew bootRun --args='--spring.profiles.active=dev'
# повністю скинути локальну базу разом із даними
docker compose -f docker-compose.dev.yml down -v
```

Профіль `prod` потребує запущеного PostgreSQL; найпростіше підняти його разом із застосунком
через [Docker Compose](#розгортання-docker-compose). Локальний запуск без Docker:

```bash
ORCHESTRATE_DB_URL=jdbc:postgresql://localhost:5432/orchestrate \
ORCHESTRATE_DB_USERNAME=orchestrate \
ORCHESTRATE_DB_PASSWORD=change-me \
ORCHESTRATE_NOTIFICATION_WEBHOOK_URL=https://hooks.example.com/orchestrate \
ORCHESTRATE_JWT_SECRET="$(openssl rand -base64 48)" \
./gradlew bootRun --args='--spring.profiles.active=prod'
```

### Тести

- `NotificationAutoConfigurationTest` (`ApplicationContextRunner`) — які біни з'являються за різних прапорців:
  канал за замовчуванням, `channel=log`/`webhook`, `enabled=false`, відсутній `webhook.url`,
  відсутній `spring-web` у classpath (`FilteredClassLoader`), власні біни застосунку (`@ConditionalOnMissingBean`),
  прив'язка властивостей.
- `NotificationPublisherTest`, `WebhookNotificationSenderTest` (`MockRestServiceServer`) — формат і доставка.
- `DevProfileNotificationTest`, `ProdProfileNotificationTest` — профілі застосунку піднімають потрібний канал
  і правильно перевизначають базові налаштування.

```bash
./gradlew :orchestrate-notification-starter:test test
```

---

## Безпека API: SecurityFilterChain, CORS, 401/403
| `TokenClaimsContributor` (публічний інтерфейс) | `identity/TokenClaimsContributor.java` |
| `HouseholdTokenClaimsContributor` | `household/internal/HouseholdTokenClaimsContributor.java` |
| `TokenAuthentication` (principal + мапа прав) | `identity/TokenAuthentication.java` |
| Перевірка прав з токена/fallback | `household/internal/HouseholdAccess.java` |
| SpEL-бін `@householdAccess` | `household/internal/HouseholdAccess.java` |


API захищене безсесійно (stateless): кожен запит до захищеного ресурсу має містити заголовок
`Authorization: Bearer <JWT>`, отриманий через `POST /api/v1/auth/login`. Сервер не створює `HttpSession`
і не видає кук.

### Ланцюг фільтрів

```
HTTP-запит
  └─ TraceIdFilter                      X-Trace-Id і MDC (також для відповідей 401/403); вхідний приймається лише як [A-Za-z0-9-]{1,64}, інакше генерується новий
  └─ springSecurityFilterChain (-100)
       ├─ CorsFilter                    preflight OPTIONS, заголовки CORS
       ├─ JwtAuthenticationFilter       Bearer-токен → SecurityContext
       ├─ ExceptionTranslationFilter    → ProblemDetailAuthenticationEntryPoint (401)
       │                                → ProblemDetailAccessDeniedHandler (403)
       └─ AuthorizationFilter           правила authorizeHttpRequests
  └─ DispatcherServlet → контролер → @PreAuthorize
```

Конфігурація — `identity/internal/SecurityConfiguration.java`:

| Налаштування | Значення | Чому |
|---|---|---|
| Сесії | `SessionCreationPolicy.STATELESS` | стан автентифікації передається токеном у кожному запиті |
| CSRF | вимкнено | браузер не підставляє Bearer-токен автоматично, кук сесії немає |
| `httpBasic`, `formLogin`, `logout` | вимкнено | вхід лише через `POST /api/v1/auth/login` |
| Method Security | `@EnableMethodSecurity` | `@PreAuthorize` на методах контролерів і сервісів |

Публічні маршрути (`permitAll`): `/api/v1/auth/**`, `POST /api/v1/users` (реєстрація), `/login`, `/error`.
Усі інші запити потребують автентифікації. Swagger UI і `/v3/api-docs` відкриті без входу лише в профілі
`dev` — їх обслуговує окремий ланцюг `DevToolsSecurityConfiguration` (`@Order(0)`, лише `GET`); в інших
профілях ці шляхи вимагають входу у веб-інтерфейс, а в `prod` springdoc вимкнений.

### Права в JWT (claims `households`)

Замість того, щоб робити запит у БД під час кожної перевірки прав, дозволи зберігаються безпосередньо в токені.

**Як це працює:**
1. Під час логіну `AuthController` збирає claims від усіх бінів `TokenClaimsContributor`.
2. `HouseholdTokenClaimsContributor` дістає з БД усі доми користувача і формує мапу вигляду:
   `{"<householdId>": ["MANAGE_CHORES", "INVITE_MEMBERS"]}`. До токена потрапляють усі доми; їх кількість
   обмежує доменне правило BR-H12 (не більше 50 на користувача).
3. `JwtService` підписує токен із цим claim.
4. `JwtAuthenticationFilter` розпаковує токен і створює `TokenAuthentication`, який зберігає `UserPrincipal` і мапу прав.
5. `HouseholdAccess` (SpEL-бін `@householdAccess`) перевіряє права:
   * якщо це `TokenAuthentication` — бере права з токена (БД не чіпаємо);
   * якщо це звичайна сесія (веб-ланцюг, тести) — fallback на `HouseholdClient` (запит у БД).

**Захищені методи сервісів:**

| Метод | Анотація |
|---|---|
| `HouseholdService.getHousehold`, `listMembers`, `getMember` | `@RequireMember` |
| `HouseholdService.create/get/revokeInvitationCode` | `@RequirePermission(INVITE_MEMBERS)` |
| `HouseholdService.updatePermissions`, `getPermissionsSummary` | `@RequirePermission(MANAGE_MEMBERS)` |
| `HouseholdService.removeMember` | `@RequirePermissionOrSelf(MANAGE_MEMBERS)` |
| `ChoreLifecycleService.listChores`, `getChore` | `@RequireMember` |
| `ChoreLifecycleService.createChore`, `updateChore`, `deleteChore` | `@RequirePermission(MANAGE_CHORES)` |
| `ChoreParticipantService.joinChore`, `listParticipants`, `getCurrentAssignment` | `@RequireMember` |
| `ChoreParticipantService.addParticipant` | `@RequirePermission(ASSIGN_PARTICIPANTS)` |
| `ChoreParticipantService.removeMember` | `@RequirePermissionOrSelf(MANAGE_CHORES)` |
| `RotationService.getScheduleInHousehold` | `@RequireMember` |
| `SwapRequestService` (усі методи) | `@RequireMember` |
| `ImageAnalysisService.analyzeRoomPhoto`, `findHistory` | `@RequireMember` |
| `ChoreCompletionService` (усі методи) | `@RequireMember` |

Усі маршрути обов'язків вкладені в дім: `/api/v1/households/{householdId}/chores/...`. Сервіс
звіряє `householdId` обов'язку з шляхом; обов'язок іншого дому дає 404 `CHORE_NOT_FOUND`, тож
учасник одного дому не може читати чи змінювати обов'язки іншого, знаючи лише їхній ідентифікатор.
Видалити запис про виконання може його виконавець або учасник із правом `MANAGE_CHORES`;
іншим — 403 `COMPLETION_DELETE_FORBIDDEN`.

Аналіз фото належить дому: `POST/GET /api/v1/households/{householdId}/image-analyses`. Колонку
`image_analyses.household_id` додає міграція `V13`; наявні записи без дому вона видаляє, бо їх
неможливо віднести до жодного дому. Історія містить лише аналізи дому зі шляху.

### Помилки 401 і 403 (RFC 9457)

Помилки фільтрів безпеки виникають до `DispatcherServlet`, тому їх формують окремі обробники в тому самому
форматі `application/problem+json`, що й `GlobalExceptionHandler`.

| Ситуація | Статус | `code` | Хто відповідає |
|---|---|---|---|
| Токен не передано | 401 | `AUTHENTICATION_REQUIRED` | `ProblemDetailAuthenticationEntryPoint`, заголовок `WWW-Authenticate: Bearer` |
| Токен підроблено, пошкоджено або прострочено | 401 | `INVALID_TOKEN` | `ProblemDetailAuthenticationEntryPoint`, `WWW-Authenticate: Bearer error="invalid_token"` |
| Бракує прав (`@PreAuthorize`) | 403 | `ACCESS_DENIED` | `ProblemDetailAccessDeniedHandler` |

```json
{
  "type": "https://orchestrate.example.com/problems/access-denied",
  "title": "Access denied",
  "status": 403,
  "detail": "You do not have permission to perform this operation.",
  "instance": "/api/v1/households/9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b/members/permissions",
  "timestamp": "2026-10-13T20:04:24.135658Z",
  "code": "ACCESS_DENIED"
}
```

Відмова `@PreAuthorize` кидає `AccessDeniedException` усередині контролера. Щоб її не перехопив загальний
`@ExceptionHandler(Exception.class)` (відповідь 500), `AccessDeniedRethrowingAdvice` з найвищим пріоритетом
повторно кидає виняток, і його обробляє `ExceptionTranslationFilter`.

Членство й права в домі перевіряються одним способом — мета-анотаціями на методах сервісів:

| Анотація | Вираз |
|---|---|
| `@RequireMember` | `@householdAccess.isMember(authentication, #householdId)` |
| `@RequirePermission(P)` | `@householdAccess.hasPermission(authentication, #householdId, 'P')` |
| `@RequirePermissionOrSelf(P)` | учасник і (`#userId` — сам користувач або має право `P`) |

`HouseholdAccess` спершу дивиться в claims токена; якщо дому чи права там немає, відповідь
підтверджується в БД, тож дім, створений після входу, і щойно видане право діють одразу.
Відкликання права, ролі чи членства набирає сили, коли спливає токен доступу (до 5 хвилин).
Стосунок до конкретного об'єкта (власник дому, ініціатор обміну, поточний відповідальний)
перевіряє сервіс і повертає 403 зі своїм кодом через `GlobalExceptionHandler`.

### CORS

`identity/internal/CorsConfig.java`. Дозволені джерела задаються явним списком у властивості
`orchestrate.security.cors.allowed-origins` (змінна оточення `ORCHESTRATE_SECURITY_CORS_ALLOWED_ORIGINS`),
за замовчуванням `http://localhost:3000,http://localhost:5173`.

| Параметр | Значення |
|---|---|
| Методи | `GET, POST, PUT, PATCH, DELETE, OPTIONS` |
| Дозволені заголовки | `Authorization`, `Content-Type`, `X-Trace-Id` |
| Доступні клієнту заголовки | `X-Trace-Id`, `Location`, `WWW-Authenticate` |
| `allowCredentials` | `false` — токен у заголовку, а не в куках |
| `maxAge` | 3600 с |

Preflight-запит із недозволеного джерела отримує 403.

### Обмеження частоти запитів

`identity/internal/RateLimitFilter` стоїть перед ланцюгами Spring Security і рахує запити з однієї
IP-адреси у фіксованому вікні (`orchestrate.rate-limit.window`, за замовчуванням 1 хвилина).
За довіреним проксі адресу клієнта визначає Tomcat із `X-Forwarded-For`.

| Точка входу | Властивість | Ліміт за вікно |
|---|---|---|
| `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /login` | `orchestrate.rate-limit.login` | 10 |
| `POST /api/v1/users` | `orchestrate.rate-limit.registration` | 5 |
| `POST /api/v1/households/join` | `orchestrate.rate-limit.join` | 10 |
| `POST /api/v1/households/{id}/image-analyses` | `orchestrate.rate-limit.image-analysis` | 10 |
| `/actuator/**` | `orchestrate.rate-limit.actuator` | 30 |

Понад ліміт — 429 `RATE_LIMITED` у форматі `application/problem+json` із заголовком `Retry-After`.
Лічильники зберігаються в пам'яті інстансу. У тестах фільтр вимкнено
(`orchestrate.rate-limit.enabled=false`), його поведінку перевіряє `RateLimitFilterTest`.

### Перевірка: 401 → вхід → 200 → 403

**curl.** Скрипт сам реєструє двох користувачів, створює дім, додає мешканця і проходить чотири кроки:

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'  # термінал 1
sh scripts/security-check.sh         # термінал 2; BASE_URL=http://localhost:8080 за замовчуванням
```

| Крок | Запит | Очікування |
|---|---|---|
| 1 | `GET /api/v1/users/me` без токена | 401 `AUTHENTICATION_REQUIRED` |
| 2 | `POST /api/v1/auth/login` | 200, `accessToken`, `tokenType: Bearer` |
| 3 | `GET /api/v1/users/me` з `Authorization: Bearer <token>` | 200, дані користувача |
| 4 | `GET /api/v1/households/{id}/members/permissions` мешканцем без `MANAGE_MEMBERS` | 403 `ACCESS_DENIED` |

**Postman / Newman.** Окрема колекція `postman/security.collection.json` з тими самими кроками, а також
перевіркою підробленого токена (401 `INVALID_TOKEN`), відсутності `Set-Cookie`, наявності claim `households`
у токені після логіну та заголовка `X-Trace-Id` у кожній відповіді:

```bash
cd postman
npx newman run security.collection.json -e env.json
```

### Тести безпеки

| Тест | Що перевіряє |
|---|---|
| `identity/internal/SecurityConfigurationTest` | 401 без токена і з підробленим токеном, 200 з валідним токеном і `@WithMockUser`, публічна реєстрація без CSRF, CORS preflight для дозволеного і недозволеного джерела, відсутність `Set-Cookie` |
| `household/rest/HouseholdPermissionsControllerTest` | `@PreAuthorize` зі SpEL: 401 анонімно, 200 з `MANAGE_MEMBERS` (з токена, без БД), 403 без права, 403 для автентифікації без `UserPrincipal` |
| `identity/internal/ProblemDetailSecurityHandlersTest` | формат ProblemDetail, коди та заголовок `WWW-Authenticate` для 401 і 403; текст внутрішнього винятку не потрапляє у відповідь |
| `household/internal/HouseholdAccessTest` | логіка біна `householdAccess`: гілка «з токена» не чіпає БД, fallback на `HouseholdClient` працює |
| `identity/internal/JwtAuthenticationFilterTest` | claims з токена потрапляють у `TokenAuthentication.permissionsIn()`, автентифікація інших типів не перезаписується |
| `identity/SecurityFlowIntegrationTest` | повний контекст із БД, Argon2id і JWT: 401 → вхід → 200 → 403, невірний пароль, підроблений токен, перевірка 403 на `invitation-code` для мешканця без `INVITE_MEMBERS`, порядок фільтрів |
| `identity/JwtServiceTest` | claim `households` з `extraClaims` потрапляє в токен |
| `identity/JwtValidatorServiceTest` | токен з іншим `iss` або без нього відхиляється |
| `*/internal/**/*ServiceMethodSecurityTest` | `@RequireMember` і `@RequirePermission` на сервісах обов'язків, обмінів, аналізу фото й домів: 403 для чужого дому, виклик доходить до реалізації для учасника з потрібним правом |
| `identity/internal/RefreshTokenServiceTest`, `integration/RefreshTokenIntegrationTest` | видача й ротація refresh-токена, повторне використання відкликаного токена відкликає всі токени користувача, вихід, видалений користувач не оновлює токен |
| `identity/internal/RateLimitFilterTest` | 429 `RATE_LIMITED` із `Retry-After` після ліміту, окремий лічильник для кожної адреси, скидання після вікна, спільний ліміт для веб- і REST-входу |
| `identity/internal/SecurityEventAuditListenerTest` | записи аудиту для успішного й невдалого входу (без пароля) та відмов у доступі; анонімні відмови не записуються |
| `identity/internal/DevToolsSecurityConfigurationTest` | Swagger UI і специфікація відкриті лише в `dev` і лише на читання |
| `common/web/TraceIdFilterTest` | `X-Trace-Id` клієнта приймається лише як `[A-Za-z0-9-]{1,64}`, інакше генерується новий |
| `common/logging/SensitiveDataMaskingThrowableConverterTest` | email і JWT маскуються в повідомленнях винятків і їхніх причин |
| `common/exception/ProblemsTest` | спільна фабрика ProblemDetail: тип, `code`, `timestamp`, порядок полів для фільтрів безпеки |
| `user/internal/security/DevAdminRoleAssignmentTest` | роль `ADMIN` для dev-адміністратора виставляється через репозиторій модуля user |

Для `@WebMvcTest` конфігурацію безпеки підключає `SecurityWebMvcTestConfiguration`, а анотація
`@WithUserPrincipal` кладе в контекст справжній `UserPrincipal`. За допомогою параметра `households`
(наприклад, `households = "4444...:MANAGE_MEMBERS"`) створюється `TokenAuthentication` з claims, що дозволяє
тестувати гілку «з токена» без запиту в БД.

## Розгортання: Docker Compose

Застосунок розгортається в ізольованому Docker-середовищі разом із PostgreSQL. Конфігурація —
[`Dockerfile`](Dockerfile), [`docker-compose.yml`](docker-compose.yml), [`.env.example`](.env.example).

### Архітектура

| Компонент | Рішення |
|---|---|
| Образ | Multi-stage: `eclipse-temurin:25-jdk` збирає Fat JAR (`./gradlew bootJar`), `eclipse-temurin:25-jre` лише запускає його |
| Користувач | Системний `orchestrate` без shell і домашньої теки — процес не працює від `root` |
| Сервіси | `gateway` (`caddy:2-alpine`, HTTPS), `app` (профіль `prod`) і `postgres:17-alpine`; дані БД — у томі `postgres-data` |
| Автозапуск | `restart: unless-stopped`; `app` стартує лише після healthcheck `postgres` (`pg_isready`) |
| Healthcheck `app` | `curl` на `GET /login` (публічна сторінка) |
| Мережа | Мережа `orchestrate` (`172.28.0.0/24`): `gateway` — `172.28.0.10`, `app` — `172.28.0.20`. Назовні відкриті лише `80`/`443` шлюзу; `8080` застосунку — тільки на `127.0.0.1` для локального налагодження |
| HTTPS | Caddy термінує TLS для `ORCHESTRATE_DOMAIN` (Let's Encrypt; для `localhost` — внутрішній центр сертифікації), переадресовує HTTP на HTTPS, додає HSTS і передає `X-Forwarded-*`. Застосунок довіряє цим заголовкам лише від адреси шлюзу (`ORCHESTRATE_TRUSTED_PROXIES`) |
| Конфігурація | Тільки змінні оточення з `.env`; без обов'язкової змінної `docker compose` не стартує |
| Міграції | Flyway `V1`–`V3` застосовуються до PostgreSQL під час старту |

### Змінні оточення

| Змінна | Призначення |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | База, користувач і пароль PostgreSQL; з них compose формує `ORCHESTRATE_DB_*` для застосунку |
| `ORCHESTRATE_JWT_SECRET` | Секрет підпису JWT, ≥32 байти (`openssl rand -base64 48`) |
| `ORCHESTRATE_NOTIFICATION_WEBHOOK_URL` | Webhook сповіщень, обов'язковий у `prod` |
| `ORCHESTRATE_SECURITY_CORS_ALLOWED_ORIGINS` | Дозволені CORS-джерела через кому |
| `ORCHESTRATE_DOMAIN` | Домен шлюзу, для якого видається TLS-сертифікат |
| `ORCHESTRATE_ACME_EMAIL` | Пошта для Let's Encrypt (необов'язково) |

`http://localhost:8080` — лише локальний доступ без шифрування; пароль, JWT і сесійна cookie
передаються назовні тільки через `https://<ORCHESTRATE_DOMAIN>`. Зовнішні тунелі не потрібні.

`.env` містить реальні секрети й ігнорується git; у репозиторії лише шаблон `.env.example`.

### Graceful shutdown

```properties
server.shutdown=graceful
spring.lifecycle.timeout-per-shutdown-phase=30s
```

Після `SIGTERM` Tomcat перестає приймати нові з'єднання, активні запити дообробляються до 30 с, далі
зупиняються біни та пул з'єднань БД. `ENTRYPOINT` в exec-формі, тож сигнал отримує саме JVM.
`stop_grace_period: 40s` у compose більший за 30 с, щоб Docker не вбив процес раніше (`SIGKILL`).

Порт `8080` прив'язаний лише до loopback, тож локальний ngrok може проксувати його командою
`ngrok http 8080`, не відкриваючи порт напряму в інтернет.

### Запуск і перевірка

```bash
cp .env.example .env          # заповнити реальні значення
docker compose up -d --build
docker compose ps             # обидва сервіси healthy
```

Застосовані міграції:

```bash
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select version, success from flyway_schema_history"'
```

Перевірка graceful shutdown: під час довгого запиту виконати `docker compose stop app` — запит
завершується успішно, контейнер виходить із кодом `143` (`128 + SIGTERM`).

У профілі `prod` логи пишуться у файл, а не в консоль:

```bash
docker compose exec app tail -n 50 logs/app.log
```

## Аудит бізнес-операцій

Бізнес-методи, позначені `@AuditAction`, фіксуються в таблиці `audit_log` (міграція `V4`) аспектом
`audit/internal/AuditLoggingAspect` (`@Around`).

| Поле | Значення |
|---|---|
| `user_id` | поточний користувач із `AuditActorProvider` (реалізує `identity`); `NULL`, якщо автентифікації немає (без FK: запис переживає видалення користувача) |
| `action`, `method_name` | назва операції з анотації та `Клас.метод` |
| `arguments`, `result` | `toString()` аргументів і результату, до 4000 символів |
| `success`, `error_type`, `error_message` | факт винятку, його клас і текст (до 2000 символів) |
| `occurred_at`, `duration_ms` | точний час початку операції та тривалість |

**Правила.**
- Виняток бізнес-методу не поглинається: аспект записує його й кидає далі (HTTP-відповіді не змінюються).
- Запис робиться в `REQUIRES_NEW` (`AuditLogWriter`), тому відкат бізнес-транзакції запис не видаляє.
- Збій самого запису аудиту лише логується й не ламає бізнес-операцію.
- `logParameters = false` вимикає збереження аргументів і тексту винятку, `logResult = false` — результату.
  Так позначено операції з кодом запрошення (`JOIN_HOUSEHOLD`, `CREATE_INVITATION_CODE`).
- Аспект зовнішній щодо Method Security (`@Order(HIGHEST_PRECEDENCE + 100)`), тому відмови `@PreAuthorize` теж потрапляють у журнал.
- Анотацію ставлять на методи реалізацій сервісів (Spring AOP перехоплює лише виклики через проксі, не `this`).
  Модуль `audit` не залежить від `identity`: користувача дає порт `AuditActorProvider`, тож анотацію
  можна ставити в будь-якому модулі, зокрема в `user`.

**Події безпеки.** `identity/internal/SecurityEventAuditListener` записує в той самий журнал:

| `action` | Коли | Що зберігається |
|---|---|---|
| `LOGIN_SUCCEEDED` | успішний вхід через API або веб-форму | `user_id` |
| `LOGIN_FAILED` | невдалий вхід | `arguments = username=<логін>`, клас винятку; пароль не зберігається |
| `ACCESS_DENIED` | відмова автентифікованому користувачу (`@PreAuthorize` або правило URL) | `user_id`, метод сервісу або `METHOD URI` |
| `REGISTER_USER` | реєстрація (`@AuditAction(logParameters = false)` на `UserServiceImpl.createUser`) | результат без пароля |

Події публікує `ProviderManager` (`DefaultAuthenticationEventPublisher`) і `SpringAuthorizationEventPublisher`
з `AuthenticationManagerConfig`. Відмови анонімним запитам (401) не записуються.

**Тести:** `AuditLoggingAspectTest` (аспект на `AspectJProxyFactory`), `AuditLogIntegrationTest`
(PostgreSQL у Testcontainers: успіх, бізнес-помилка, відсутність секретів у журналі).

## Actuator: адміністратор і зміна рівня логування

Ланцюг `identity/internal/ActuatorSecurityConfiguration` обробляє весь `/actuator/**` (HTTP Basic, без сесій):
`health` і `info` відкриті, решта лише для `ROLE_ADMIN`. Неекспонований ендпоінт (`env`, `beans`, `heapdump`)
повертає адміністратору 404, анонімному клієнту 401, а не редирект на `/login`.

**Адміністратор.** `user/internal/security/AdminAccountInitializer` під час старту створює користувача з роллю
`ADMIN` або підвищує наявного й приводить пароль до заданого. Роль потрапляє в Spring Security через
`JpaUserDetailsService`, тому той самий обліковий запис працює і для Actuator (HTTP Basic), і для бізнес-API (JWT).

| Змінна | Призначення |
|---|---|
| `ORCHESTRATE_ADMIN_EMAIL` | логін адміністратора; порожні обидві змінні — адміністратор не створюється |
| `ORCHESTRATE_ADMIN_PASSWORD` | пароль, 12–128 символів (`PasswordPolicy`); задано лише одну змінну або пароль поза цими межами — застосунок не стартує |

У профілі `dev` адміністратор — `dev.admin@orchestrate.test` / `dev-password-123` (його створює `DevUserSeeder`,
роль `ADMIN` виставляє `DevAdminRoleAssignment`).

**Зміна рівня логування без перезапуску.** Пакет `genius.project.orchestrate.audit` базово має рівень `INFO`
(`application.properties`). На `DEBUG` аспект аудиту пише `Audited operation started/finished` для кожної
бізнес-операції з `@AuditAction`.

```bash
curl -u dev.admin@orchestrate.test:dev-password-123 http://localhost:8080/actuator/loggers/genius.project.orchestrate.audit
curl -X POST -u dev.admin@orchestrate.test:dev-password-123 -H 'Content-Type: application/json' \
  -d '{"configuredLevel": "DEBUG"}' http://localhost:8080/actuator/loggers/genius.project.orchestrate.audit
curl -X POST -u dev.admin@orchestrate.test:dev-password-123 -H 'Content-Type: application/json' \
  -d '{"configuredLevel": null}' http://localhost:8080/actuator/loggers/genius.project.orchestrate.audit
```

Повний сценарій (401 без пароля → INFO → бізнес-операція → DEBUG → та сама операція → скидання):
`scripts/actuator-check.sh`. Зміна діє до перезапуску застосунку.

**Тести:** `identity/internal/ActuatorSecurityIntegrationTest` (401/403/200/404, деталі `health` лише для ADMIN,
бізнес-API без JWT), `identity/internal/LoggersEndpointIntegrationTest` (INFO → DEBUG → скидання, DEBUG-рядки в
консолі лише після зміни, 401 без пароля, 400 на невідомий рівень), `user/internal/security/AdminAccountInitializerTest`.
