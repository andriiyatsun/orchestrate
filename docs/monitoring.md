# Моніторинг

Документ пояснює, як перевірити, чи застосунок працює, і які в нього метрики. Використано Spring Boot Actuator.

## Зміст

1. [Ендпоінти](#1-ендпоінти)
2. [Стан](#2-стан)
3. [Відомості про застосунок](#3-відомості-про-застосунок)
4. [Метрики](#4-метрики)
5. [Рівень логування](#5-рівень-логування)

## 1. Ендпоінти

Увімкнені лише чотири. Вхід через HTTP Basic.

| Адреса | Хто | Що дає |
|---|---|---|
| `/actuator/health` | усі, деталі лише `ADMIN` | стан |
| `/actuator/info` | усі | відомості про застосунок |
| `/actuator/metrics` | `ADMIN` | метрики |
| `/actuator/loggers` | `ADMIN` | рівні логування, можна змінювати |

## 2. Стан

`/actuator/health/readiness` перевіряє стан застосунку і доступність бази. Цю адресу використовує Docker. Gemini та webhook на готовність не впливають.

## 3. Відомості про застосунок

`/actuator/info` показує назву, опис, дані збірки та версію Java.

## 4. Метрики

Одна метрика: `GET /actuator/metrics/<назва>`.

| Метрика | Що рахує |
|---|---|
| `orchestrate.ai.analysis` | тривалість аналізу фото, тег `outcome`: `success`, `cached`, `fallback` |
| `orchestrate.swap.requests` | запити на обмін за статусом |
| `orchestrate.batch.jobs` | завдання Spring Batch за станом |
| `orchestrate.batch.items` | оброблені записи за завданням, кроком і типом |
| `orchestrate.audit.write.failures` | незбережені записи аудиту |
| `orchestrate.notification.failures` | недоставлені webhook-сповіщення |
| `cache.gets` | звернення до кешу, теги `cache`, `result` |
| `tasks.scheduled.execution` | запуски задач планувальника |

## 5. Рівень логування

Змінюється без перезапуску і діє до перезапуску. Приклад для `dev`:

```bash
curl -X POST -u admin@orchestrate.test:admin-password-123 \
  -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}' \
  http://localhost:8080/actuator/loggers/genius.project.orchestrate.audit
```
