# Orchestrate — схема бази даних

Опис реляційної схеми: таблиці, стовпці, обмеження цілісності та правила роботи з БД.
Бізнес-правила, скінченні автомати й стратегії обміну — окремо в [`README.md`](README.md).

## Зміст

- [1. Схема й конфігурація](#1-схема-й-конфігурація)
- [2. Таблиці](#2-таблиці)
- [3. Стовпці](#3-стовпці)
- [4. Цілісність: зовнішні ключі, CHECK, індекси](#4-цілісність-зовнішні-ключі-check-індекси)
- [5. Правила БД](#5-правила-бд)

---

## 1. Схема й конфігурація

| Що | Де |
|---|---|
| DDL | `src/main/resources/db/migration/`: `V1__init_schema.sql`, `V2__user_credentials.sql`, `V3__user_roles.sql`, `V4__audit_log.sql`, `V5__shedlock.sql`, `V6__image_analyses.sql`, `V7__integrity.sql`, `V8__completion_cycle.sql`, `V9__swap_requests_created_at_timestamptz.sql` |
| Міграції | Flyway (`spring.flyway.enabled=true`), каталог `classpath:db/migration` |
| База | PostgreSQL 17 — єдина СУБД у всіх середовищах. Локально: `jdbc:postgresql://localhost:5432/orchestrate`, користувач і пароль `orchestrate` (піднімає `docker-compose.dev.yml`) |
| База в профілі `prod` | PostgreSQL 17: `spring.datasource.*` з `ORCHESTRATE_DB_URL`, `ORCHESTRATE_DB_USERNAME`, `ORCHESTRATE_DB_PASSWORD` — обов'язкові, без значень за замовчуванням (див. [розгортання в Docker](README.md#розгортання-docker-compose)) |
| База в тестах | PostgreSQL 17 у Testcontainers: `TestcontainersConfiguration` підключається через `@ServiceConnection` |
| Схема проти коду | `spring.jpa.hibernate.ddl-auto=validate` — Hibernate лише перевіряє відповідність, нічого не створює |
| SQL у журналі | `spring.jpa.show-sql=true`, `format_sql=true` |
| Сесія | `spring.jpa.open-in-view=false` — зв'язані дані збираються всередині транзакції сервісу |
| Іменування | `pk_*` — первинні ключі, `fk_*` — зовнішні, `uq_*` — унікальні, `chk_*` — CHECK, `idx_*` — індекси |

## 2. Таблиці

| № | Таблиця | Модуль | Призначення | Ключ |
|---|---|---|---|---|
| 1 | `users` | `user` | профілі користувачів | `id` UUID |
| 2 | `households` | `household` | домогосподарства | `id` UUID |
| 3 | `memberships` | `household` | членство: один рядок = один учасник одного дому | `(household_id, user_id)` |
| 4 | `membership_permissions` | `household` | набір прав учасника | `(household_id, user_id, permission)` |
| 5 | `invitation_codes` | `household` | активний код запрошення | `code` VARCHAR(32) |
| 6 | `chores` | `chore` | обов'язки дому та їхня періодичність | `id` UUID |
| 7 | `chore_participants` | `chore` | група ротації обов'язку | `(chore_id, user_id)` |
| 8 | `rotation_schedules` | `chore` | поточний стан ротації, один рядок на обов'язок | `chore_id` |
| 9 | `rotation_order` | `chore` | впорядкований `baseOrder` ротації | `(chore_id, position)` |
| 10 | `chore_completions` | `chore` | факти виконання та підтвердження | `id` UUID |
| 11 | `swap_requests` | `swap` | запити на обмін чергою | `id` UUID |
| 12 | `scheduled_swaps` | `swap` / `chore` | відкладений обмін для `TEMPORARY`: замінює відповідального лише у своєму циклі, базовий порядок не змінює | `id` UUID |
| 13 | `audit_log` | `audit` | журнал аудиту бізнес-операцій: один рядок = один виклик `@AuditAction` | `id` UUID |

## 3. Стовпці

| Таблиця | Колонка | Тип | Null | Примітка |
|---|---|---|---|---|
| `users` | `id` | `UUID` | NOT NULL | первинний ключ |
| `users` | `display_name` | `VARCHAR(100)` | NOT NULL | ім'я для показу |
| `users` | `email` | `VARCHAR(254)` | NOT NULL | `uq_users_email`, зберігається в нижньому регістрі |
| `users` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент реєстрації |
| `users` | `password_hash` | `VARCHAR(255)` | NULL | Argon2id-хеш у форматі PHC (міграція `V2`); `NULL` — акаунт без пароля, увійти не може |
| `users` | `enabled` | `BOOLEAN` | NOT NULL | `DEFAULT TRUE` (міграція `V2`); `FALSE` блокує вхід |
| `users` | `deleted_at` | `TIMESTAMP WITH TIME ZONE` | NULL | позначка анонімізації (міграція `V12`); `NULL` — активний користувач, інакше вхід закритий, а `displayName`/`email` уже анонімізовані |
| `households` | `id` | `UUID` | NOT NULL | первинний ключ |
| `households` | `name` | `VARCHAR(120)` | NOT NULL | назва дому |
| `households` | `owner_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `households` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент створення |
| `memberships` | `household_id` | `UUID` | NOT NULL | частина PK, FK → `households.id`, `CASCADE` |
| `memberships` | `user_id` | `UUID` | NOT NULL | частина PK, FK → `users.id`, `CASCADE` |
| `memberships` | `joined_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | коли учасник приєднався |
| `membership_permissions` | `household_id` | `UUID` | NOT NULL | частина PK, входить у складений FK → `memberships` |
| `membership_permissions` | `user_id` | `UUID` | NOT NULL | частина PK, входить у складений FK → `memberships` |
| `membership_permissions` | `permission` | `VARCHAR(50)` | NOT NULL | частина PK; `MANAGE_CHORES`, `CONFIRM_COMPLETIONS`, `ASSIGN_PARTICIPANTS`, `INVITE_MEMBERS`, `MANAGE_MEMBERS` |
| `invitation_codes` | `code` | `VARCHAR(32)` | NOT NULL | первинний ключ |
| `invitation_codes` | `household_id` | `UUID` | NOT NULL | `uq_invitation_codes_household` — один активний код на дім |
| `invitation_codes` | `created_by_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `invitation_codes` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент генерації |
| `invitation_codes` | `expires_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | кінець строку дії |
| `chores` | `id` | `UUID` | NOT NULL | первинний ключ |
| `chores` | `household_id` | `UUID` | NOT NULL | FK → `households.id`, `CASCADE` |
| `chores` | `name` | `VARCHAR(120)` | NOT NULL | назва обов'язку |
| `chores` | `description` | `VARCHAR(1000)` | NULL | опис |
| `chores` | `recurrence_days` | `INT` | NOT NULL | `chk_chores_recurrence`: 1…365 |
| `chores` | `requires_confirmation` | `BOOLEAN` | NOT NULL | чи потребує підтвердження виконання |
| `chores` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент створення |
| `chore_participants` | `chore_id` | `UUID` | NOT NULL | частина PK, FK → `chores.id`, `CASCADE` |
| `chore_participants` | `user_id` | `UUID` | NOT NULL | частина PK, FK → `users.id`, `CASCADE` |
| `chore_participants` | `joined_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | коли учасник приєднався до групи |
| `chore_participants` | `added_by_admin` | `BOOLEAN` | NOT NULL | `DEFAULT FALSE`; додано адміністратором, а не самим учасником |
| `rotation_schedules` | `chore_id` | `UUID` | NOT NULL | первинний ключ, FK → `chores.id`, `CASCADE` |
| `rotation_schedules` | `current_index` | `INT` | NOT NULL | `DEFAULT 0`, `chk_rotation_schedules_index`: >= 0 |
| `rotation_schedules` | `current_cycle_number` | `INT` | NOT NULL | `DEFAULT 0`, `chk_rotation_schedules_cycle`: >= 0 |
| `rotation_schedules` | `cycle_started_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | початок поточного циклу |
| `rotation_schedules` | `version` | `BIGINT` | NOT NULL | `DEFAULT 0` (міграція `V7`); лічильник оптимістичного блокування |
| `rotation_order` | `chore_id` | `UUID` | NOT NULL | частина PK, FK → `rotation_schedules.chore_id`, `CASCADE` |
| `rotation_order` | `position` | `INT` | NOT NULL | частина PK; 0-based позиція в `baseOrder` |
| `rotation_order` | `user_id` | `UUID` | NOT NULL | FK → `users.id`, `CASCADE`; `uq_rotation_order_user` |
| `chore_completions` | `id` | `UUID` | NOT NULL | первинний ключ |
| `chore_completions` | `chore_id` | `UUID` | NOT NULL | FK → `chores.id`, `CASCADE` |
| `chore_completions` | `completed_by_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `chore_completions` | `completed_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент відмітки виконання |
| `chore_completions` | `status` | `VARCHAR(20)` | NOT NULL | `chk_chore_completions_status`: `NOT_REQUIRED`, `PENDING`, `CONFIRMED`, `REJECTED` |
| `chore_completions` | `confirmed_by_user_id` | `UUID` | NULL | FK → `users.id`, `RESTRICT`; заповнюється при `CONFIRMED` / `REJECTED` |
| `chore_completions` | `confirmed_at` | `TIMESTAMP WITH TIME ZONE` | NULL | `chk_chore_completions_confirmation`: разом із `confirmed_by_user_id` |
| `chore_completions` | `cycle_number` | `INT` | NULL | міграція `V8`; номер циклу ротації; `NULL` — рядок створено до `V8`, номер не відновлюється |
| `chore_completions` | `version` | `BIGINT` | NOT NULL | `DEFAULT 0` (міграція `V7`); лічильник оптимістичного блокування |
| `swap_requests` | `id` | `UUID` | NOT NULL | первинний ключ |
| `swap_requests` | `chore_id` | `UUID` | NOT NULL | FK → `chores.id`, `CASCADE` |
| `swap_requests` | `initiator_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `swap_requests` | `receiver_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `swap_requests` | `status` | `VARCHAR(20)` | NOT NULL | `chk_swap_requests_status`: `PENDING`, `ACCEPTED`, `REJECTED` |
| `swap_requests` | `swap_type` | `VARCHAR(20)` | NOT NULL | `chk_swap_requests_swap_type`: `PERMANENT`, `TEMPORARY` |
| `swap_requests` | `cycle_number` | `INT` | NULL | `chk_swap_requests_cycle_number`: обов'язковий для `TEMPORARY`, заборонений для `PERMANENT` |
| `swap_requests` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент створення; у коді — `Instant` (міграція `V9`) |
| `swap_requests` | `version` | `BIGINT` | NOT NULL | `DEFAULT 0` (міграція `V7`); лічильник оптимістичного блокування |
| `scheduled_swaps` | `id` | `UUID` | NOT NULL | первинний ключ |
| `scheduled_swaps` | `chore_id` | `UUID` | NOT NULL | FK → `chores.id`, `CASCADE` |
| `scheduled_swaps` | `from_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `scheduled_swaps` | `to_user_id` | `UUID` | NOT NULL | FK → `users.id`, `RESTRICT` |
| `scheduled_swaps` | `cycle_number` | `INT` | NOT NULL | цикл, у якому обмін замінює відповідального; після переходу на наступний цикл запис не діє й прибирається |
| `scheduled_swaps` | `created_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент створення |
| `audit_log` | `id` | `UUID` | NOT NULL | первинний ключ |
| `audit_log` | `occurred_at` | `TIMESTAMP WITH TIME ZONE` | NOT NULL | момент початку виклику |
| `audit_log` | `user_id` | `UUID` | NULL | поточний користувач; без FK (див. BR-D12); `NULL` — анонімний виклик |
| `audit_log` | `action` | `VARCHAR(100)` | NOT NULL | предметна назва операції з `@AuditAction` |
| `audit_log` | `method_name` | `VARCHAR(255)` | NOT NULL | `Клас.метод` |
| `audit_log` | `arguments` | `VARCHAR(4000)` | NULL | аргументи; довші значення обрізаються з `…`; `NULL`, якщо логування параметрів вимкнене |
| `audit_log` | `result` | `VARCHAR(4000)` | NULL | результат; `NULL` для `void` і при помилці |
| `audit_log` | `success` | `BOOLEAN` | NOT NULL | чи завершився метод без винятку |
| `audit_log` | `error_type` | `VARCHAR(255)` | NULL | повна назва класу винятку |
| `audit_log` | `error_message` | `VARCHAR(2000)` | NULL | повідомлення винятку |
| `audit_log` | `duration_ms` | `BIGINT` | NOT NULL | `chk_audit_log_duration`: >= 0 |

## 4. Цілісність: зовнішні ключі, CHECK, індекси

### Зовнішні ключі

| Таблиця.колонка | Ціль | `ON DELETE` | Причина |
|---|---|---|---|
| `households.owner_id` | `users.id` | `RESTRICT` | власника не можна видалити, поки існує дім |
| `memberships.household_id` | `households.id` | `CASCADE` | дім зникає разом із членствами |
| `memberships.user_id` | `users.id` | `CASCADE` | користувач зникає разом зі своїми членствами |
| `membership_permissions.(household_id, user_id)` | `memberships` | `CASCADE` | права не існують без членства |
| `invitation_codes.household_id` | `households.id` | `CASCADE` | код зникає разом із домом |
| `invitation_codes.created_by_user_id` | `users.id` | `RESTRICT` | автор коду має існувати |
| `chores.household_id` | `households.id` | `CASCADE` | обов'язки належать дому |
| `chore_participants.chore_id` | `chores.id` | `CASCADE` | участь не існує без обов'язку |
| `chore_participants.user_id` | `users.id` | `CASCADE` | участь не існує без користувача |
| `rotation_schedules.chore_id` | `chores.id` | `CASCADE` | розклад належить обов'язку |
| `rotation_order.chore_id` | `rotation_schedules.chore_id` | `CASCADE` | порядок належить розкладу |
| `rotation_order.user_id` | `users.id` | `CASCADE` | у порядку лише наявні користувачі |
| `chore_completions.chore_id` | `chores.id` | `CASCADE` | історія виконань належить обов'язку |
| `chore_completions.completed_by_user_id` | `users.id` | `RESTRICT` | виконавець має існувати — історія не «пливе» |
| `chore_completions.confirmed_by_user_id` | `users.id` | `RESTRICT` | підтверджувач має існувати |
| `swap_requests.chore_id` | `chores.id` | `CASCADE` | запити не існують без обов'язку |
| `swap_requests.initiator_user_id` | `users.id` | `RESTRICT` | ініціатор має існувати |
| `swap_requests.receiver_user_id` | `users.id` | `RESTRICT` | отримувач має існувати |
| `scheduled_swaps.chore_id` | `chores.id` | `CASCADE` | відкладений обмін належить обов'язку |
| `scheduled_swaps.from_user_id` / `to_user_id` | `users.id` | `RESTRICT` | обмін лишається в БД і ігнорується, а не зникає тихо |

### CHECK-обмеження

| Обмеження | Умова |
|---|---|
| `chk_chores_recurrence` | `recurrence_days BETWEEN 1 AND 365` |
| `chk_users_role` | `role IN ('USER','ADMIN')`; до міграції `V7` називалося `ck_users_role` |
| `chk_membership_permissions_permission` | `permission IN ('MANAGE_CHORES','CONFIRM_COMPLETIONS','ASSIGN_PARTICIPANTS','INVITE_MEMBERS','MANAGE_MEMBERS')` (`V7`, розширено у `V11`) |
| `chk_rotation_schedules_index` | `current_index >= 0` |
| `chk_rotation_schedules_cycle` | `current_cycle_number >= 0` |
| `chk_rotation_order_position` | `position >= 0` (міграція `V7`) |
| `chk_chore_completions_status` | `status IN ('NOT_REQUIRED','PENDING','CONFIRMED','REJECTED')` |
| `chk_chore_completions_confirmation` | `CONFIRMED`/`REJECTED` → `confirmed_by_user_id` і `confirmed_at` обидва `NOT NULL`; `PENDING`/`NOT_REQUIRED` → обидва `NULL` (посилено в `V7`) |
| `chk_swap_requests_status` | `status IN ('PENDING','ACCEPTED','REJECTED')` |
| `chk_swap_requests_swap_type` | `swap_type IN ('PERMANENT','TEMPORARY')` |
| `chk_swap_requests_initiator_receiver` | `initiator_user_id <> receiver_user_id` |
| `chk_swap_requests_cycle_number` | `TEMPORARY` → `cycle_number IS NOT NULL`; `PERMANENT` → `cycle_number IS NULL` |
| `chk_chore_completions_cycle_number` | `cycle_number >= 0` (міграція `V8`) |
| `chk_scheduled_swaps_cycle_number` | `cycle_number >= 0` (міграція `V7`) |
| `chk_scheduled_swaps_participants` | `from_user_id <> to_user_id` (міграція `V7`) |
| `chk_audit_log_duration` | `duration_ms >= 0` |
| `chk_audit_log_outcome` | `success = TRUE` → `error_type` і `error_message` `NULL`; `success = FALSE` → `error_type IS NOT NULL` |

### Унікальність та індекси

| Об'єкт | Що забезпечує |
|---|---|
| `uq_users_email` | email унікальний |
| `uq_invitation_codes_household` | один активний код на дім |
| `uq_rotation_order_user` | користувач не дублюється в ротації |
| `uq_chore_completions_chore_cycle` | частковий унікальний індекс: на пару `(chore_id, cycle_number)` — щонайбільше один рядок зі статусом, відмінним від `REJECTED` (міграція `V8`) |
| `idx_chores_household` | вибірка обов'язків дому |
| `idx_chore_completions_chore` | вибірка історії виконань |
| `idx_chore_completions_status_completed_at` | вибірка виконань за статусом і часом завершення (міграція `V7`) |
| `idx_swap_requests_chore` | вибірка запитів обов'язку |
| `idx_swap_requests_pending` | перевірка дублю `PENDING` за парою учасників |
| `idx_scheduled_swaps_chore_cycle` | пошук відкладених обмінів поточного циклу та очищення старіших |
| `idx_memberships_user` | доми користувача |
| `idx_audit_log_occurred_at`, `idx_audit_log_user`, `idx_audit_log_action` | вибірка журналу аудиту за часом, користувачем, операцією |

## 5. Правила БД

| № | Правило |
|---|---|
| BR-D1 | Первинні ключі — `UUID`, значення формує застосунок (`UUID.randomUUID()`); у схемі немає `DEFAULT` для `id`, тому вставка рядка без `id` не передбачена. Для `swap_requests` `@GeneratedValue` теж не використовується (міграція `V9` цього не змінювала — це рішення рівня мапінгу). |
| BR-D2 | Значення переліків зберігаються **рядками** (`status`, `swap_type`, `permission`) і обмежені `CHECK`. Застосунок зобов'язаний писати рядкові значення; числові коди (`ORDINAL`) порушили б `CHECK`. |
| BR-D3 | `CHECK` — остання лінія оборони: сервіс валідує правило й повертає зрозумілу помилку, БД відхиляє неузгоджений рядок незалежно від сервісу. |
| BR-D4 | Політика `ON DELETE`: `CASCADE` — коли рядок є частиною цілого (`memberships` → дім, `chore_*` → обов'язок, `rotation_order` → розклад, `swap_requests`/`scheduled_swaps` → обов'язок); `RESTRICT` — коли посилання є історичним або довідковим (власник дому, автор коду, виконавець і підтверджувач виконання, учасники обміну). |
| BR-D5 | `UNIQUE` там, де бізнес-правило вимагає «рівно один активний»: `uq_invitation_codes_household`. Для пари «обов'язок + ініціатор + отримувач» `UNIQUE` свідомо немає — обмеження стосується лише статусу `PENDING` і забезпечується застосунком разом з `idx_swap_requests_pending`. |
| BR-D6 | Таблиці-зв'язки мають складений первинний ключ: `memberships`, `membership_permissions`, `chore_participants`, `rotation_order`. |
| BR-D7 | Часові типи: усі часові колонки — `TIMESTAMP WITH TIME ZONE`, у коді — `Instant`. `swap_requests.created_at` приведено до цього ж типу міграцією `V9`; наявні значення трактуються як UTC. |
| BR-D8 | Схема не використовує діалектних типів понад `UUID`, `VARCHAR`, `INT`, `BOOLEAN`, `TIMESTAMP`, тому переноситься на PostgreSQL без змін. |
| BR-D9 | Зміна схеми — тільки новою міграцією (`V2__*.sql`); застосований файл не редагується. `ddl-auto=validate` нічого не створює і не змінює — розбіжність схеми й сутностей валить старт застосунку. |
| BR-D10 | Колонка `version` (`@Version`, міграція `V7`) є в `rotation_schedules`, `swap_requests` і `chore_completions`: одночасне оновлення того самого рядка відхиляється, а застосунок повертає 409 `CONCURRENT_MODIFICATION`. Зміна порядку ротації теж збільшує `rotation_schedules.version`, бо колекція `rotation_order` належить цьому рядку. |
| BR-D11 | Крос-модульні зовнішні ключі вимагають наявних рядків у цільових таблицях: `user`, `household` і `chore` мають бути заповнені в БД раніше за `swap_requests` і `scheduled_swaps`, інакше вставка відхиляється `FK`-перевіркою. |
| BR-D12 | `audit_log` пишеться в **окремій транзакції** (`SpringDataAuditLogRepository.save` з `Propagation.REQUIRES_NEW`): відкат бізнес-транзакції через помилку валідації чи бізнес-правила не знищує запис. `user_id` без FK — запис історичний і переживає видалення користувача. Збій запису аудиту журналюється в `JpaAuditLogService` і не підміняє оригінальний виняток бізнес-методу. |
| BR-D16 | Статистика виконань (`GET /api/v1/households/{householdId}/statistics`) рахується одним агрегатним запитом: `SELECT completed_by_user_id, chore_id, COUNT(*) FROM chore_completions WHERE chore_id IN (SELECT id FROM chores WHERE household_id = :householdId) AND completed_at >= :from AND completed_at < :to AND status IN ('CONFIRMED','NOT_REQUIRED') GROUP BY completed_by_user_id, chore_id`. Цей запит обслуговує наявний індекс `idx_chore_completions_status_completed_at` (міграція `V7`), тому нового індексу не додається. Назви обов'язків беруться окремим запитом до `chores` за домом, мешканці — з `memberships`. |
| BR-D15 | `users.deleted_at` (міграція `V12`) — єдине місце, де зберігається факт видалення. Фізичного `DELETE FROM users` немає: на `users` посилаються `chore_completions`, `swap_requests` і `audit_log` з `ON DELETE RESTRICT`. Індекс `idx_users_deleted_at` прискорює вибірку активних користувачів. Хеш пароля очищується в тій самій транзакції; колонка вже NULL-дозволена з `V2`, тому обмеження не знімалось. |
| BR-D14 | `V10__remove_former_members_from_rotations.sql` — разова очистка (узгоджений виняток із принципу «не виправляти дані автоматично»): прибирає з `chore_participants` і `rotation_order` користувачів без членства в домі, перенумеровує позиції `0..n-1`, зберігає відповідального (або передає чергу наступному), видаляє їхні `scheduled_swaps` і відхиляє їхні `PENDING`-запити, збільшуючи `version`. `cycle_number` не змінюється. Далі таке прибирання робиться у транзакції виходу учасника, без міграцій. |
| BR-D13 | «Одне виконання на цикл» забезпечує частковий унікальний індекс `uq_chore_completions_chore_cycle` з умовою `WHERE status <> 'REJECTED'`. Відхилене виконання не блокує повторну відмітку в тому самому циклі. Рядки з `cycle_number IS NULL` не конфліктують між собою, бо `NULL` у PostgreSQL не дорівнює сам собі. |
