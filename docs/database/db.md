# База даних

**Повний опис таблиць:** [`schema`](schema/README.md)
(колонки, ключі, обмеження, індекси, діаграми; генерується утилітою tbls)

## Підключення

| Середовище | База |
|---|---|
| dev | [`../../docker-compose.dev.yml`](../../docker-compose.dev.yml), `localhost:5432`, логін і пароль `orchestrate` |
| prod | змінні `ORCHESTRATE_DB_URL`, `ORCHESTRATE_DB_USERNAME`, `ORCHESTRATE_DB_PASSWORD` у [`application.properties`](../../src/main/resources/application.properties) |
| тести | Testcontainers, [`TestcontainersConfiguration`](../../src/test/java/genius/project/orchestrate/TestcontainersConfiguration.java) |

Скрізь PostgreSQL 17.

## Схема

- Таблиці створює Flyway з [`db/migration`](../../src/main/resources/db/migration/) (V1–V18).
- Зміна схеми: тільки новий файл `V19__...sql`. Старі файли не змінювати.
- Hibernate схему лише перевіряє (`ddl-auto=validate` у [`application.properties`](../../src/main/resources/application.properties)).

Міграції, які змінюють наявні дані:

| Міграція | Що робить з даними |
|---|---|
| [V10](../../src/main/resources/db/migration/V10__remove_former_members_from_rotations.sql) | прибирає з черг людей, які вийшли з домівки |
| [V11](../../src/main/resources/db/migration/V11__assign_participants_permission.sql) | видає `ASSIGN_PARTICIPANTS` усім, хто має `MANAGE_CHORES` |
| [V13](../../src/main/resources/db/migration/V13__image_analyses_household.sql) | видаляє всі рядки `image_analyses` |

## Таблиці

| Група | Таблиці |
|---|---|
| Користувачі | [`users`](schema/public.users.md), [`refresh_tokens`](schema/public.refresh_tokens.md) |
| Домівки | [`households`](schema/public.households.md), [`memberships`](schema/public.memberships.md), [`membership_permissions`](schema/public.membership_permissions.md), [`invitation_codes`](schema/public.invitation_codes.md) |
| Обов'язки і черга | [`chores`](schema/public.chores.md), [`chore_participants`](schema/public.chore_participants.md), [`rotation_schedules`](schema/public.rotation_schedules.md), [`rotation_order`](schema/public.rotation_order.md), [`chore_completions`](schema/public.chore_completions.md), `chore_proposals` |
| Обміни | [`swap_requests`](schema/public.swap_requests.md), [`scheduled_swaps`](schema/public.scheduled_swaps.md) |
| Інше | [`audit_log`](schema/public.audit_log.md), [`image_analyses`](schema/public.image_analyses.md), `user_notifications` |

Не документуються (створюють бібліотеки): `flyway_schema_history`, `shedlock` ([V5](../../src/main/resources/db/migration/V5__shedlock.sql)), `batch_*` ([V15](../../src/main/resources/db/migration/V15__batch_schema.sql)).

## Зв'язки сутностей (Spring Data JPA)

```mermaid
erDiagram
    HOUSEHOLD ||--o{ MEMBERSHIP : "OneToMany"
    HOUSEHOLD ||--o| INVITATION_CODE : "OneToOne"
    CHORE ||--o{ CHORE_PARTICIPANT : "OneToMany"
    CHORE ||--o{ CHORE_COMPLETION : "OneToMany"
```

| Зв'язок | Як описаний |
|---|---|
| домівка і членства | `@OneToMany` та `@ManyToOne` |
| код запрошення і домівка | `@OneToOne` |
| обов'язок, учасники та виконання | `@OneToMany` та `@ManyToOne` |
| права учасника | `@ElementCollection`, таблиця `membership_permissions` |
| порядок черги | `@ElementCollection` з `@OrderColumn`, таблиця `rotation_order` |

Користувач пов'язаний з іншими сутностями через `userId`, без JPA-зв'язку, щоб модулі не залежали від сутності іншого модуля.

## Кастомні запити

### Derived Queries

| Метод | Що робить |
|---|---|
| `findByEmail` | шукає користувача за email |
| `findByChoreIdOrderByCreatedAtDesc` | запити на обмін, нові спочатку |
| `existsByChoreIdAndCycleNumberAndStatusNot` | чи є вже виконання в цьому циклі |
| `countByExpiresAtAfter` | кількість чинних кодів запрошення |

### `@Query`

| Метод | Що робить |
|---|---|
| `countByHouseholdAndPeriod` | статистика виконань за період з групуванням |
| `findAllByHouseholdIdWithParticipants` | обов'язки з учасниками одним запитом (`JOIN FETCH`) |
| `findAllByHouseholdIdWithPermissions` | учасники з правами одним запитом |
| `deleteAllExpired` | масове видалення старих тимчасових обмінів |
| `countByStatusNative` | нативний SQL: кількість запитів за статусами |

## Оновити документацію

Після кожної нової міграції:

1. Допиши описи нових колонок, ключів, індексів у [`.tbls.yml`](../../.tbls.yml).
2. Підніми базу і застосуй міграції:
   ```bash
   docker compose -f docker-compose.dev.yml up -d
   ./gradlew bootRun --args='--spring.profiles.active=dev'   # після старту Ctrl+C
   ```
3. Згенеруй:

   Linux
   ```bash
   export ORCHESTRATE_DB_PASSWORD=orchestrate
   docker run --rm --network host -e ORCHESTRATE_DB_PASSWORD -v "$PWD":/work -w /work ghcr.io/k1low/tbls doc --rm-dist
   ```
   Windows (PowerShell)
   ```powershell
   $env:ORCHESTRATE_DB_PASSWORD = "orchestrate"
   docker run --rm -v "${PWD}:/work" -w /work ghcr.io/k1low/tbls doc --rm-dist "postgres://orchestrate:$($env:ORCHESTRATE_DB_PASSWORD)@host.docker.internal:5432/orchestrate?sslmode=disable"
   ```
4. Закоміть `schema` разом з міграцією.

Файли в `schema` вручну не редагувати.