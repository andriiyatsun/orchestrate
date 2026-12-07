# Кеш і Spring Batch

## 1. Кеш

Caffeine, конфігурація `common/config/CacheConfiguration`. Кожен модуль оголошує свої кеші біном `CacheDefinition`. Запис і очищення виконуються після коміту транзакції.

| Кеш | Ключ | Значення | Розмір | Строк | Очищення |
|---|---|---|---|---|---|
| `chore-households` | `choreId` | дім обов'язку | 10 000 | 1 година | видалення обов'язку |
| `room-analyses` | дім і SHA-256 фото | результат моделі | 200 | 24 години | за строком |

Правила:

- права й членство не кешуються;
- відсутній обов'язок і резервний результат (`fallback = true`) у кеш не потрапляють;
- результат фото не спільний між домами;
- запис в історії аналізів створюється і для відповіді з кешу;
- після видалення цілого дому запис `chore-households` живе до кінця строку: ідентифікатор обов'язку повторно не видається.

Статистика: `GET /actuator/metrics/cache.gets` (теги `cache`, `result`).

## 2. Spring Batch

Стартер `spring-boot-starter-batch-jdbc`, таблиці `BATCH_*` створює міграція `V15__batch_schema.sql`, автозапуск завдань вимкнено. Файли лежать у теці `orchestrate.batch.directory` (у Docker — том `batch-data`).

### 2.1. Експорт і очищення журналу аудиту

- Крок `exportAuditLog`: записи, старші за межу `before`, порціями по 500 пишуться в CSV.
- Крок `purgeExportedAuditLog`: виконується лише після успішного експорту і видаляє ідентифікатори, прочитані з цього файлу.
- Запуск: щодня о 03:30 (ShedLock `AuditLogExport`), строк зберігання `orchestrate.audit.retention=P90D`.
- Ручний запуск (роль `ADMIN`): `POST /api/v1/admin/audit-log/exports?before=2026-09-01T00:00:00Z`.
- Повторний запуск тієї самої завершеної межі: `409 AUDIT_EXPORT_ALREADY_DONE`.

### 2.2. Імпорт обов'язків із CSV

`POST /api/v1/households/{householdId}/chores/imports`, поле `file`, право `MANAGE_CHORES`.

```
name,description,recurrenceDays,requiresConfirmation
Посуд,"Помити, витерти",1,true
```

Рядки перевіряються обмеженнями `ChoreCreateRequest` і записуються через `ChoreLifecycleService`. Помилкові рядки пропускаються (до 100) і повертаються у звіті з номером і причиною. Порції по 20 рядків комітяться окремо: якщо ліміт пропусків перевищено, раніше збережені порції лишаються. Завантажений файл видаляється після завдання.

### 2.3. Результати з автотестів

| Завдання | Прочитано | Записано | Пропущено |
|---|---|---|---|
| `auditExportJob`, експорт | 2 | 2 | 0 |
| `auditExportJob`, видалення | 2 | 2 | 0 |
| `choreImportJob` | 7 | 2 | 5 |

Метрики: `orchestrate.batch.jobs` (завдання, стан), `orchestrate.batch.items` (завдання, крок, тип).

## 3. Інші метрики

| Метрика | Що рахує |
|---|---|
| `orchestrate.ai.analysis` | тривалість аналізу фото, тег `outcome`: `success`, `cached`, `fallback` |
| `orchestrate.audit.write.failures` | незбережені записи аудиту |
| `orchestrate.notification.failures` | недоставлені webhook-сповіщення |
| `orchestrate.swap.requests` | запити на обмін за статусом |
| `tasks.scheduled.execution` | запуски задач планувальника |

Готовність: `GET /actuator/health/readiness` перевіряє стан застосунку й БД. Gemini та webhook у готовність не входять.
