# Звіт. Групове завдання, тема 12: планування завдань

## 1. Завдання

1. Створити 3 фонові завдання через `@Scheduled`.
2. Створити 3 фонові завдання через ShedLock.
3. Перевірити логіку роботи при двох запущених інстансах.
4. Завантажити звіт та архів проєкту на DistEdu.

## 2. Задачі `@Scheduled`

Три локальні задачі з `fixedDelay`. Вони лише читають дані й пишуть результат у лог, ShedLock не використовують, тому виконуються на кожному інстансі.

| Задача | Клас | Що пише в лог | Інтервал |
|---|---|---|---|
| Активні коди запрошення | `ActiveInvitationCodesLogJob` | кількість кодів, які ще не прострочені | `PT1M` |
| Діагностика інстанса | `InstanceDiagnosticsJob` | порт, хост, pid, uptime, пам'ять, потоки | `PT1M` |
| Запити на обмін в очікуванні | `PendingSwapRequestsLogJob` | кількість `swap_requests` зі статусом `PENDING` | `PT1M` |

Приклад (`ActiveInvitationCodesLogJob`):

```java
@Scheduled(initialDelayString = "${orchestrate.scheduling.active-invitation-log.initial-delay:PT10S}",
        fixedDelayString = "${orchestrate.scheduling.active-invitation-log.interval:PT1M}")
public void logActiveInvitationCodes() {
    Instant now = clock.instant();
    long active = invitationCodeRepository.countActive(now);
    log.info("Active invitation codes: count={}, at={}", active, now);
}
```

Інтервали винесені у `application.properties` (`orchestrate.scheduling.*`). Планувальник увімкнено `@EnableScheduling` у `common/config/InfrastructureConfiguration`.

Усі три задачі демонстраційні: їх вмикає властивість `orchestrate.scheduling.demo.enabled`, у профілі `prod` вона вимкнена.

## 3. Задачі ShedLock

### 3.1. Інфраструктура

- Залежності: `net.javacrumbs.shedlock:shedlock-spring:7.12.0`, `shedlock-provider-jdbc-template:7.12.0`.
- Таблиця `shedlock` створюється міграцією Flyway `V5__shedlock.sql`:

```sql
CREATE TABLE shedlock (
                          name        VARCHAR(64)  NOT NULL,
                          lock_until  TIMESTAMP(3) NOT NULL,
                          locked_at   TIMESTAMP(3) NOT NULL,
                          locked_by   VARCHAR(255) NOT NULL,
                          CONSTRAINT pk_shedlock PRIMARY KEY (name)
);
```

- Конфігурація (`InfrastructureConfiguration`): `@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")` і бін `LockProvider` на `JdbcTemplateLockProvider` з `usingDbTime()`, тобто час замків береться з годинника БД.

### 3.2. Задачі

| Задача | Клас | Розклад | Замок (`name`) | `lockAtLeastFor` | `lockAtMostFor` |
|---|---|---|---|---|---|
| Видалення прострочених кодів запрошення | `InvitationCodeCleanupJob` | cron, кожні 10 хв | `InvitationCodeCleanup` | `PT1M` | `PT9M` |
| Видалення застарілих відкладених обмінів | `ScheduledSwapCleanupJob` | cron, кожні 15 хв | `ScheduledSwapCleanup` | `PT1M` | `PT14M` |
| Нагадування про непідтверджені виконання | `PendingCompletionReminderJob` | `fixedDelay`, 30 хв | `PendingCompletionReminder` | `PT1M` | `PT9M` |

- `InvitationCodeCleanupJob` видаляє коди, прострочені довше за 24 години (`expires_at < now - retention`).
- `ScheduledSwapCleanupJob` видаляє записи `scheduled_swaps`, номер циклу яких менший за поточний цикл ротації завдання.
- Навіщо окрема задача `ScheduledSwapCleanupJob`, якщо `advance()` теж чистить: під час переходу на новий цикл застарілі обміни видаляються лише для одного завдання. Задача є страховкою для всіх завдань, наприклад, якщо запис лишився після збою. Завдання без розкладу ротації вона не чіпає.
- `PendingCompletionReminderJob` знаходить `chore_completions` зі статусом `PENDING` старше за 24 години і для кожного дому надсилає сповіщення `chore.pending-completions` з кількістю, найстарішим виконанням і мешканцями, які мають право `CONFIRM_COMPLETIONS`.

Приклад (`InvitationCodeCleanupJob`):

```java
@Scheduled(cron = "${orchestrate.scheduling.invitation-cleanup.cron:0 */10 * * * *}")
@SchedulerLock(name = "InvitationCodeCleanup", lockAtLeastFor = "PT1M", lockAtMostFor = "PT9M")
public void purgeExpiredInvitationCodes() { ... }
```

### 3.3. Вибір параметрів замка

- Імена замків унікальні й коротші за 64 символи.
- `lockAtMostFor` більший за реальну тривалість задачі (мілісекунди) і менший за інтервал запуску.
- `lockAtLeastFor = PT1M` не дає другому вузлу повторно запустити задачу одразу після першого.
- ShedLock не гарантує Exactly-Once, тому задачі ідемпотентні: очищення видаляє записи за умовою, нагадування даних не змінює.

## 4. Перевірка на двох інстансах

### 4.1. Запуск

Обидва інстанси працюють із однією спільною БД (PostgreSQL). Другий інстанс запускається з профілем `instance2`, який змінює лише порт (`server.port=8082`).

Спільна БД: PostgreSQL 17 у Docker (`postgres:17-alpine`, база `orchestrate`). Обидва інстанси підключаються до неї через змінні оточення `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`. Міграції Flyway, зокрема `V5__shedlock.sql`, застосовує перший інстанс при старті. Перший інстанс працює з профілем `dev` на порту 8080, другий — з профілями `dev,instance2` на порту 8082. Для скорочення часу перевірки інтервали `@Scheduled`-задач зменшено до 10 секунд, а cron очищення кодів запрошення — до 30 секунд.

![Запуск двох інстансів](img.png)

### 4.2. `@Scheduled` працює на обох інстансах

Усі три локальні задачі пишуть рядки в лог кожного інстанса: `Active invitation codes`, `Instance diagnostics` (з полем `port`, що показує, який вузол пише рядок) і `Pending swap requests`.

![Старт і лог інстанса на порту 8080](img_1.png)

![Старт і лог інстанса на порту 8082](img_2.png)

На порту 8080 `port=8080` у рядках діагностики, на порту 8082 — `port=8082`. Обидва вузли незалежно повторюють усі три рядки з інтервалом ~10 секунд упродовж усього часу роботи, що підтверджує: `@Scheduled`-задачі без ShedLock виконуються на кожному інстансі окремо.

### 4.3. ShedLock-задача виконується лише на одному інстансі

Для швидкої перевірки cron очищення кодів запрошення передано аргументом запуску: `--orchestrate.scheduling.invitation-cleanup.cron="*/30 * * * * *"`.

![Лог інстанса на порту 8080: cleanup finished](img_3.png)

![Лог інстанса на порту 8082 за той самий інтервал: cleanup finished відсутній](img_4.png)

О 14:52:00 на інстансі з портом 8080 з'явився рядок `Invitation code cleanup finished: removed=0`. За цей самий проміжок часу (14:51:42–14:52:27) інстанс на порту 8082 жодного разу не вивів цей рядок, хоча обидва вузли продовжували писати `Active invitation codes`, `Instance diagnostics` і `Pending swap requests` паралельно. Це підтверджує, що задачу `InvitationCodeCleanupJob` захопив лише один вузол.

Стан таблиці замків після роботи обох інстансів (дочекались природних спрацювань усіх трьох задач, без зміни cron для `ScheduledSwapCleanup` і `PendingCompletionReminder`):

```sql
select name, locked_by, locked_at, lock_until from shedlock;
```

![Вміст таблиці shedlock](img_5.png)

Таблиця містить по одному рядку на кожну з трьох ShedLock-задач: `PendingCompletionReminder`, `ScheduledSwapCleanup`, `InvitationCodeCleanup`. Поле `locked_by` показує ім'я хоста (`lera`), з якого запущено обидва інстанси; розмежування вузлів видно за `locked_at`/`lock_until` у поєднанні з логами відповідного вікна. Кожен запис має власний `lock_until`, що відповідає значенню `lockAtMostFor` цієї задачі, і оновлюється наступним успішним запуском.

### 4.4. Перевірка тестами

Тести за темою запущено командою:

```powershell
.\gradlew.bat :test --tests "*ActiveInvitationCodesLogJobTest" --tests "*InstanceDiagnosticsJobTest" --tests "*PendingSwapRequestsLogJobTest" --tests "*InvitationCodeCleanupJobTest" --tests "*ScheduledSwapCleanupJobTest" --tests "*ScheduledJobsIntegrationTest"
```

Результат: 12 тестів, 0 помилок, 0 пропущених, загальний час 29.694 с, успішність 100%.

| Клас | Тестів | Час |
|---|---|---|
| `ScheduledSwapCleanupJobTest` | 1 | 1.572 с |
| `InstanceDiagnosticsJobTest` | 2 | 0.148 с |
| `ActiveInvitationCodesLogJobTest` | 1 | 0.051 с |
| `InvitationCodeCleanupJobTest` | 2 | 0.008 с |
| `ScheduledJobsIntegrationTest` | 5 | 24.137 с |
| `PendingSwapRequestsLogJobTest` | 1 | 0.066 с |

`ScheduledJobsIntegrationTest` працює на PostgreSQL через Testcontainers і містить 5 сценаріїв:

1. видаляються лише коди запрошення, прострочені довше за 24 години;
2. створюється запис у `shedlock`, а повторний запуск, поки замок чинний, пропускається;
3. після спливу замка задача виконується знову;
4. видаляються обміни минулих циклів, а поточний і майбутні лишаються;
5. обміни завдання без розкладу ротації не чіпаються.

![Результат тестів](img_6.png)

## 5. Висновки

- Створено 3 задачі `@Scheduled` (`ActiveInvitationCodesLogJob`, `InstanceDiagnosticsJob`, `PendingSwapRequestsLogJob`) і 3 задачі ShedLock (`InvitationCodeCleanupJob`, `ScheduledSwapCleanupJob`, `PendingCompletionReminderJob`).
- `@Scheduled`-задачі виконуються на кожному інстансі незалежно, ShedLock-задачі — лише на одному вузлі за раз, що підтверджено логами обох інстансів і вмістом таблиці `shedlock`.
- Усі три ShedLock-задачі зафіксовані в таблиці замків із коректними `lockAtMostFor`, що відповідають їхній реальній тривалості.
- Усі 12 тестів за темою проходять (100%). Інтеграційні тести на PostgreSQL підтверджують роботу замків ShedLock і коректність очищення даних.