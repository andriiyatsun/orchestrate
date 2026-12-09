# Звіт: Spring Boot Actuator — захист службових ендпоінтів і динамічна зміна рівня логування (Лекція 11)

## 1. Мета

Підключити Spring Boot Actuator до застосунку Orchestrate, відокремити публічні перевірки стану від адміністративних
ендпоінтів, захистити їх через Spring Security та показати зміну рівня логування пакета без перезапуску.

## 2. Конфігурація Actuator

Залежність `../../../build.gradle.kts`:

```kotlin
implementation("org.springframework.boot:spring-boot-starter-actuator")
```

`../../../src/main/resources/application.properties`:

```properties
management.endpoints.web.exposure.include=health,info,metrics,loggers
management.endpoints.access.default=read-only
management.endpoint.loggers.access=unrestricted
management.endpoint.health.show-details=when-authorized
management.endpoint.health.roles=ADMIN
management.endpoint.health.probes.enabled=true
management.endpoint.health.group.readiness.include=readinessState,db

info.app.name=Orchestrate
info.app.description=Household chore distribution between the members of a household
management.info.env.enabled=true
management.info.build.enabled=true
management.info.java.enabled=true

# Базовий рівень пакета для сценарію динамічної зміни рівня логування
logging.level.genius.project.orchestrate.audit=INFO
```

| Налаштування | Ефект |
|---|---|
| `exposure.include` | У вебі доступні лише `health`, `info`, `metrics`, `loggers`; `env`, `beans`, `heapdump` не експонуються |
| `access.default=read-only` | Усі ендпоінти за замовчуванням дозволяють лише читання |
| `loggers.access=unrestricted` | Для `loggers` дозволено ще й зміну рівня (`POST`) |
| `health.show-details=when-authorized`, `roles=ADMIN` | Деталі стану (БД, диск) бачить лише `ADMIN`; анонімний клієнт отримує тільки `status` |
| `info.app.*`, `management.info.*`, `springBoot { buildInfo() }` | `info` повертає назву й опис застосунку, версію та час збірки, версію Java |
| `health.group.readiness` | `/actuator/health/readiness` перевіряє стан застосунку й БД |

## 3. Конфігурація безпеки

Файл `identity/internal/ActuatorSecurityConfiguration.java` — окремий `SecurityFilterChain` з найвищим пріоритетом:

```java
@Bean
@Order(0)
SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http) throws Exception {
    return http
            .securityMatchers(matchers -> matchers
                    .requestMatchers(EndpointRequest.toAnyEndpoint())
                    .requestMatchers("/actuator/**"))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                    .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(Customizer.withDefaults())
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers(EndpointRequest.to("health", "info")).permitAll()
                    .anyRequest().hasRole("ADMIN"))
            .build();
}
```

Ланцюг розділяє три рівні доступу:

| Ресурс | Правило |
|---|---|
| `/actuator/health`, `/actuator/info` | публічні (перевірки для балансувальника, Kubernetes) |
| решта `/actuator/**` (`loggers`, `metrics`, неекспоновані `env`, `beans`) | лише роль `ADMIN`, автентифікація HTTP Basic без сесій |
| `/api/**` | окремий ланцюг `apiFilterChain` (JWT); без токена — `401` |
| решта вебу | `webFilterChain` (форма входу `/login`) |

Ланцюг охоплює весь `/actuator/**`, а не лише експоновані ендпоінти: інакше запит до неекспонованого
ендпоінта потрапив би у вебланцюг і отримав би перенаправлення на `/login` замість `404`.

Роль `ADMIN` береться з колонки `users.role` через `JpaUserDetailsService` (authority `ROLE_ADMIN`),
тому один і той самий обліковий запис працює і для Actuator (Basic), і для бізнес-API (JWT).

## 4. Запуск і перевірка

Застосунок запущено у профілі `dev` (H2, JDK 25):

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
.\gradlew bootRun
```

Для перевірки використано dev-користувачів, яких створює `DevUserSeeder` (пароль за замовчуванням `dev-password-123`):

| Користувач | Роль | Призначення в перевірці |
|---|---|---|
| `dev.admin@orchestrate.test` | `ADMIN` (виставляє `DevAdminRoleAssignment`) | адміністративні операції |
| `dev.resident@orchestrate.test` | `USER` | перевірка заборони доступу (`403`) |
| `dev.owner@orchestrate.test` | `USER` | бізнес-операція зі створення дому (JWT) |

Усі кроки автоматизовано скриптом `../../../scripts/actuator-check.sh`; повний вивід — `evidence/01-actuator-check.txt`.

```sh
sh scripts/actuator-check.sh
```

### 4.1. Блокування неавторизованого доступу

| № | Запит | Очікувано | Отримано |
|---|---|---|---|
| 1 | `GET /actuator/health` без пароля | 200 | **200** |
| 2 | `GET /actuator/info` без пароля | 200 | **200** |
| 3 | `GET /actuator/loggers` без пароля | 401 | **401** |
| 4 | `GET /actuator/metrics` без пароля | 401 | **401** |
| 5 | `GET /actuator/env` без пароля | 401 | **401** |
| 6 | `GET /actuator/loggers` з хибним паролем | 401 | **401** |
| 7 | `GET /actuator/loggers`, користувач без ролі `ADMIN` | 403 | **403** |
| 8 | `GET /actuator/loggers`, `ADMIN` | 200 | **200** |
| 9 | `GET /actuator/metrics`, `ADMIN` | 200 | **200** |
| 10 | `GET /actuator/env`, `ADMIN` (не експонований) | 404 | **404** |
| 11 | `GET /api/v1/households` без токена | 401 | **401** |

Заголовки відповідей (`evidence/03-http-responses.txt`): для запиту без пароля сервер повертає
`401` із `WWW-Authenticate: Basic realm="Realm"`, для користувача без ролі — `403`.

Деталі `health` залежать від ролі:

```text
Анонімно:  {"groups":["liveness","readiness"],"status":"UP"}
ADMIN:     {"components":{"db":{...,"status":"UP"},"diskSpace":{...},"livenessState":...,"readinessState":...},"status":"UP"}
```

**Скріншоти (одна команда — один знімок):**

Запуск застосунку: команда й початок завантаження, потім завершений старт.

![Команда запуску](evidence/shot-01-bootrun-command.png)
![Застосунок запущено](evidence/shot-02-startup-complete.png)

Публічні ендпоінти без пароля: `200`.

![health без пароля — 200](evidence/shot-03-health-anonymous.png)
![info без пароля — 200](evidence/shot-04-info-anonymous.png)

Службові ендпоінти без пароля або з хибним паролем: `401`.

![loggers без пароля — 401](evidence/shot-05-loggers-anonymous-401.png)
![metrics без пароля — 401](evidence/shot-06-metrics-anonymous-401.png)
![loggers із хибним паролем — 401](evidence/shot-07-loggers-wrong-password-401.png)

Користувач без ролі `ADMIN`: `403`.

![loggers від користувача без ролі — 403](evidence/shot-08-loggers-user-403.png)

`ADMIN`: `200` для експонованого ендпоінта, `404` для неекспонованого.

![loggers від ADMIN — 200](evidence/shot-09-loggers-admin-200.png)
![env від ADMIN — 404](evidence/shot-10-env-admin-404.png)

Бізнес-API без JWT: `401`.

![API без токена — 401](evidence/shot-11-business-api-without-token-401.png)

## 5. Сценарій динамічної зміни рівня логування

Пакет: `genius.project.orchestrate.audit`. Аспект `AuditLoggingAspect` пише повідомлення
`Audited operation started/finished` на рівні `DEBUG` для кожного методу з `@AuditAction`.
Бізнес-операція сценарію — створення домогосподарства (`POST /api/v1/households`, дія `CREATE_HOUSEHOLD`).

| Крок | Команда | Результат |
|---|---|---|
| 1 | `GET /actuator/loggers/genius.project.orchestrate.audit` | `{"configuredLevel":"INFO","effectiveLevel":"INFO"}` |
| 2 | `POST /api/v1/households` (власник, JWT) | `201`; у консолі лише `INFO`-рядок `Household created`, рядків аспекту немає |
| 3 | `POST /actuator/loggers/genius.project.orchestrate.audit` `{"configuredLevel":"DEBUG"}` (ADMIN) | `204` |
| 4 | `GET /actuator/loggers/genius.project.orchestrate.audit` | `{"configuredLevel":"DEBUG","effectiveLevel":"DEBUG"}` |
| 5 | `POST /api/v1/households` (та сама операція) | `201`; у консолі з'явились `DEBUG`-повідомлення аспекту |
| 6 | `POST /actuator/loggers/genius.project.orchestrate.audit` `{"configuredLevel":null}` | `204`, рівень скинуто |

Застосунок під час сценарію не перезапускався.

Приклад зміни рівня:

```powershell
curl.exe -X POST -u dev.admin@orchestrate.test:dev-password-123 `
  -H "Content-Type: application/json" `
  -d '{\"configuredLevel\":\"DEBUG\"}' `
  http://localhost:8080/actuator/loggers/genius.project.orchestrate.audit
```

### 5.1. Діагностичні повідомлення в консолі

Фрагмент консолі (`evidence/02-console-log.txt`, SQL Hibernate прибрано). Перший запис — операція до зміни рівня,
наступні — після переходу на `DEBUG`:

```text
17:15:54.804 [http-nio-8080-exec-7] INFO  [traceId=c3cd2957-…] g.p.o.h.i.HouseholdServiceImpl - Household created: householdId=e1e79a7c-…, ownerId=00000000-…-0000000000d1
17:15:56.394 [http-nio-8080-exec-10] DEBUG [traceId=f1a31e9f-…] g.p.o.a.internal.AuditLoggingAspect - Audited operation started: action=CREATE_HOUSEHOLD, method=HouseholdServiceImpl.createHousehold(..), userId=00000000-…-0000000000d1
17:15:56.439 [http-nio-8080-exec-10] INFO  [traceId=f1a31e9f-…] g.p.o.h.i.HouseholdServiceImpl - Household created: householdId=8840100f-…, ownerId=00000000-…-0000000000d1
17:15:56.450 [http-nio-8080-exec-10] DEBUG [traceId=f1a31e9f-…] g.p.o.a.internal.AuditLoggingAspect - Audited operation finished: action=CREATE_HOUSEHOLD, method=HouseholdServiceImpl.createHousehold, success=true, durationMs=46
```

До зміни рівня `DEBUG`-рядків аспекту немає; після — з'являються пара `started` / `finished` з тим самим `traceId`.

**Скріншоти сценарію (одна команда — один знімок, консоль застосунку окремими знімками):**

Крок 1. Початковий рівень пакета — `INFO`.

![Початковий рівень INFO](evidence/shot-12-level-info.png)

Крок 2. Створення домогосподарства до зміни рівня (вхід власника і `POST`, відповідь `201`) та консоль застосунку:
лише `INFO`-рядок `Household created`, рядків `Audited operation …` немає.

![Створення домогосподарства до зміни рівня](evidence/shot-13-household-before-debug.png)
![Консоль до зміни рівня](evidence/shot-14-console-before-debug.png)

Крок 3. Зміна рівня на `DEBUG` без перезапуску (`204`) і перевірка (`effectiveLevel: DEBUG`).

![POST DEBUG](evidence/shot-15-set-debug.png)
![Рівень DEBUG](evidence/shot-16-level-debug.png)

Крок 4. Та сама операція після зміни рівня (`201`) та консоль: з'явилась пара `DEBUG`-рядків
`Audited operation started` / `finished` (нижні рядки знімка).

![Створення домогосподарства після зміни рівня](evidence/shot-17-household-after-debug.png)
![Консоль після зміни рівня](evidence/shot-18-console-after-debug.png)

Крок 5. Скидання налаштованого рівня (`configuredLevel: null`).

![Скидання рівня](evidence/shot-19-reset-level.png)

### 5.2. Скидання рівня

Після `{"configuredLevel":null}` налаштований рівень пакета видаляється, і пакет успадковує рівень батьківського
логера: `GET` повертає `{"effectiveLevel":"DEBUG"}` без `configuredLevel`. Батьківський логер
`genius.project.orchestrate` має рівень `DEBUG` у `logback-test.xml`, який лежить у `../../../src/main/resources` і тому діє
в усіх профілях, отже скидання повертає пакет до `DEBUG`, а не до `INFO` із `application.properties`. Щоб повернути
`INFO`, надішліть `{"configuredLevel":"INFO"}`.

## 6. Автоматизовані тести

Налаштування безпеки та сценарій зміни рівня логування покрито тестами (Spring Boot Test, MockMvc, H2; Docker не потрібен).
Запуск:

```powershell
.\gradlew :test --tests "*AdminAccountInitializerTest" --tests "*ActuatorSecurityIntegrationTest" --tests "*LoggersEndpointIntegrationTest"
```

Результат: `BUILD SUCCESSFUL`, усі 31 тест пройшли.

| Клас | Тестів | Пройшло | Що перевіряє |
|---|---|---|---|
| `AdminAccountInitializerTest` | 9 | 9 | створення й підвищення адміністратора, нормалізація email, відмова старту при одній змінній або короткому паролі, повторний запуск нічого не змінює |
| `ActuatorSecurityIntegrationTest` | 14 | 14 | `health` та `info` без пароля, `401` / `403` / `200` для `loggers` і `metrics`, деталі `health` лише для `ADMIN`, `404` для неекспонованих `env` і `beans`, бізнес-API без JWT і з Basic-даними — `401` |
| `LoggersEndpointIntegrationTest` | 8 | 8 | початковий рівень `INFO`, зміна на `DEBUG`, поява `DEBUG`-рядків аспекту в консолі лише після зміни, їх зникнення після повернення на `INFO`, скидання `configuredLevel`, `401` без пароля, `403` для користувача без ролі, `400` для невідомого рівня |

Тести перевіряють ті самі правила, що й ручна перевірка з розділів 4 і 5: `LoggersEndpointIntegrationTest` захоплює
вивід консолі й підтверджує, що рядки `Audited operation started/finished` з'являються тільки після `POST` з рівнем `DEBUG`.

Інші інтеграційні тести проєкту використовують Testcontainers (PostgreSQL) і потребують запущеного Docker; на машині,
де виконувалась перевірка, Docker не було, тому вони тут не запускались.

## 7. Висновки

- Actuator підключено; експоновано лише `health`, `info`, `metrics`, `loggers`, решта недоступні (`404`).
- Публічними є тільки `health` і `info`; решта вимагає HTTP Basic з роллю `ADMIN`: без пароля — `401`,
  без ролі — `403`, для `ADMIN` — `200`. Деталі `health` бачить лише `ADMIN`.
- Бізнес-API лишається під власним JWT-ланцюгом і не залежить від правил Actuator.
- Рівень логування пакета змінено через `POST /actuator/loggers/...` без перезапуску; `DEBUG`-повідомлення
  аспекту аудиту з'явились у консолі одразу після зміни.
- Правила доступу та зміну рівня логування підтверджено автоматизованими тестами (31 тест, усі пройшли).
