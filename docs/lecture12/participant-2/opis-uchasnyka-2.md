# Учасник 2: конфігурація планувальника, ShedLock-задача і перевірка на двох інстансах

## 1. Конфігурація пулу планувальника

Файл `src/main/resources/application.properties`:

```properties
spring.task.scheduling.pool.size=4
spring.task.scheduling.thread-name-prefix=orchestrate-scheduler-
spring.task.scheduling.shutdown.await-termination=true
spring.task.scheduling.shutdown.await-termination-period=30s
```

| Властивість | Значення | Навіщо |
|---|---|---|
| `pool.size` | 4 | Кілька задач можуть виконуватися паралельно, одна довга задача не блокує інші |
| `thread-name-prefix` | `orchestrate-scheduler-` | У логах видно, що запис зробив потік планувальника |
| `shutdown.await-termination` | true | Під час зупинки планувальник чекає завершення активних задач |
| `shutdown.await-termination-period` | 30s | Максимальний час очікування; узгоджено з `spring.lifecycle.timeout-per-shutdown-phase=30s` |

`@EnableScheduling` і `@EnableSchedulerLock` уже підключені в `common/scheduling/SchedulingConfiguration` (зона Учасника 1), тому Учасник 2 їх не дублює.

## 2. Профіль другого інстансу

Файл `src/main/resources/application-instance2.properties`:

```properties
server.port=8082
```

Запуск другого інстансу з тією самою БД:

```bash
java -jar build/libs/orchestrate-0.0.1-SNAPSHOT.jar                                 # порт 8080
java -jar build/libs/orchestrate-0.0.1-SNAPSHOT.jar --spring.profiles.active=instance2   # порт 8082
```

Для спільної БД у перевірці використано файлову H2 з `AUTO_SERVER=TRUE` (`SPRING_DATASOURCE_URL`), бо Docker/PostgreSQL на машині не було.

## 3. ShedLock-задача: нагадування про непідтверджені виконання

Клас `chore/internal/PendingCompletionReminderJob.java`.

```java
@Scheduled(fixedDelayString = "${orchestrate.scheduling.pending-completion-reminder.interval:PT30M}")
@SchedulerLock(name = "PendingCompletionReminder", lockAtLeastFor = "PT1M", lockAtMostFor = "PT9M")
public void remindPendingCompletions() { /* підрахунок PENDING і запис у лог */ }
```

- Що робить: рахує `chore_completions` зі `status = 'PENDING'` і `completed_at` старше за поріг (`PT24H`), пише кількість у лог.
- Ідемпотентність: задача тільки читає дані, нічого не змінює і нікого не сповіщає. Повторний запуск дає той самий результат.
- Ім'я замка `PendingCompletionReminder` унікальне серед задач проєкту.
- `lockAtMostFor = PT9M` значно більше за тривалість одного запиту з лічильником (мілісекунди), тому замок не спливає під час роботи.
- `lockAtLeastFor = PT1M` не дає двом вузлам запустити задачу майже одночасно після старту.
- Поріг і інтервал винесено в `orchestrate.scheduling.pending-completion-reminder.*`.

## 4. Перевірка на двох інстансах

Артефакти: `docs/lecture12/participant-2/evidence/`:
- `startup-lines.txt`: старт обох інстансів і рядок нагадування;
- `node-8080-app.log`, `node-8082-app.log`: повні логи;
- `http-check.txt`: `/actuator/health` на обох портах.

Результат:

```
8080 12:48:07.743  Tomcat started on port 8080
8080 12:48:07.763  [orchestrate-scheduler-1] Pending completion reminder ... count=0
8082 12:48:11.802  Tomcat started on port 8082
8082               нагадування не виконувалося: замок PendingCompletionReminder утримував 8080
health: 8080 HTTP 200, 8082 HTTP 200
```

Спостереження:
- Обидва інстанси піднялися з однією БД, кожен на своєму порту.
- Задача ShedLock виконалася на першому вузлі при старті. На другому рядків немає, бо чинний замок (`lockAtLeastFor = PT1M`) зайнятий першим вузлом. Це та сама поведінка, що очікується від ShedLock.
- Через 30 хв (інтервал) задача знову спрацює на тому вузлі, який захопить замок.

## 5. Обмеження

- Скріншоти не знімалися, передано текстові логи та відповіді HTTP.
- Нагадування лише пише в лог. Надсилання користувачам не реалізовано.
- Тривалість «30 хв» між запусками не перевірялась: прогін був коротким.
- Інтеграційний тест для цієї задачі не написано.
