# orchestrate

## Description

Схема бази даних застосунку Orchestrate (PostgreSQL 17, міграції Flyway V1-V15).

## Tables

| Name | Columns | Comment | Type |
| ---- | ------- | ------- | ---- |
| [public.users](public.users.md) | 8 | Акаунти користувачів. Тут лежить пошта, хеш пароля, роль і ознака анонімізації акаунта. Рядки користувачів з бази не видаляються, а анонімізуються, бо на них посилається історія виконань і обмінів. | BASE TABLE |
| [public.households](public.households.md) | 4 | Домівки (групи людей, які ділять обов'язки). У кожної домівки є власник. | BASE TABLE |
| [public.memberships](public.memberships.md) | 3 | Хто в якій домівці живе. Один рядок означає одну людину в одній домівці. Одна людина не може бути в одній домівці двічі. | BASE TABLE |
| [public.membership_permissions](public.membership_permissions.md) | 3 | Права учасника в домівці. Один рядок означає одне право однієї людини в одній домівці. Те саме право не можна видати одній людині в одній домівці двічі. | BASE TABLE |
| [public.invitation_codes](public.invitation_codes.md) | 5 | Код, за яким людина приєднується до домівки. У домівки може бути лише один код. | BASE TABLE |
| [public.chores](public.chores.md) | 7 | Обов'язки домівки, наприклад прибирання кухні чи винесення сміття. | BASE TABLE |
| [public.chore_participants](public.chore_participants.md) | 4 | Група виконавців обов'язку, тобто мешканці, які можуть його виконувати. Один рядок означає одну людину в групі одного обов'язку. Одна людина не може бути в групі одного обов'язку двічі. | BASE TABLE |
| [public.rotation_schedules](public.rotation_schedules.md) | 5 | Стан черги по обов'язку, тобто хто зараз відповідальний і який іде цикл. Один рядок на один обов'язок. Сам порядок людей лежить у таблиці rotation_order. | BASE TABLE |
| [public.rotation_order](public.rotation_order.md) | 3 | Порядок людей у черзі по обов'язку. Один рядок означає одну людину на одній позиції. | BASE TABLE |
| [public.chore_completions](public.chore_completions.md) | 9 | Відмітки про виконання обов'язків та їх підтвердження. Один рядок означає одну відмітку. | BASE TABLE |
| [public.swap_requests](public.swap_requests.md) | 9 | Запити на обмін чергою. Одна людина пропонує іншій помінятися чергою на обов'язок. | BASE TABLE |
| [public.scheduled_swaps](public.scheduled_swaps.md) | 6 | Погоджений тимчасовий обмін, який діє лише в одному вказаному циклі. Базовий порядок черги він не змінює. | BASE TABLE |
| [public.audit_log](public.audit_log.md) | 11 | Журнал викликів методів застосунку, позначених @AuditAction. Один рядок означає один виклик. Таблиця не має зв'язків з іншими таблицями, тому записи лишаються навіть після видалення користувача. | BASE TABLE |
| [public.image_analyses](public.image_analyses.md) | 12 | Історія аналізів фото кімнат за допомогою моделі. Один рядок означає один виклик моделі. Пов'язана лише з домівкою, зв'язку з користувачем немає. | BASE TABLE |
| [public.refresh_tokens](public.refresh_tokens.md) | 6 | Токени для оновлення входу без повторного введення пароля. У базі лежить тільки хеш токена, сам токен не зберігається. | BASE TABLE |

## Relations

```mermaid
erDiagram

"public.households" }o--|| "public.users" : "FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.memberships" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.memberships" }o--|| "public.households" : "FOREIGN KEY (household_id) REFERENCES households(id) ON DELETE CASCADE"
"public.membership_permissions" }o--|| "public.memberships" : "FOREIGN KEY (household_id, user_id) REFERENCES memberships(household_id, user_id) ON DELETE CASCADE"
"public.invitation_codes" }o--|| "public.users" : "FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.invitation_codes" |o--|| "public.households" : "FOREIGN KEY (household_id) REFERENCES households(id) ON DELETE CASCADE"
"public.chores" }o--|| "public.households" : "FOREIGN KEY (household_id) REFERENCES households(id) ON DELETE CASCADE"
"public.chore_participants" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.chore_participants" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.rotation_schedules" |o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.rotation_order" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.rotation_order" }o--|| "public.rotation_schedules" : "FOREIGN KEY (chore_id) REFERENCES rotation_schedules(chore_id) ON DELETE CASCADE"
"public.chore_completions" }o--o| "public.users" : "FOREIGN KEY (confirmed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.chore_completions" }o--|| "public.users" : "FOREIGN KEY (completed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.chore_completions" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (initiator_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (receiver_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.swap_requests" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.scheduled_swaps" }o--|| "public.users" : "FOREIGN KEY (from_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.scheduled_swaps" }o--|| "public.users" : "FOREIGN KEY (to_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.scheduled_swaps" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.image_analyses" }o--|| "public.households" : "FOREIGN KEY (household_id) REFERENCES households(id) ON DELETE CASCADE"
"public.refresh_tokens" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"

"public.users" {
  uuid id
  varchar_100_ display_name
  varchar_254_ email
  timestamp_with_time_zone created_at
  varchar_255_ password_hash
  boolean enabled
  varchar_20_ role
  timestamp_with_time_zone deleted_at
}
"public.households" {
  uuid id
  varchar_120_ name
  uuid owner_id FK
  timestamp_with_time_zone created_at
}
"public.memberships" {
  uuid household_id FK
  uuid user_id FK
  timestamp_with_time_zone joined_at
}
"public.membership_permissions" {
  uuid household_id FK
  uuid user_id FK
  varchar_50_ permission
}
"public.invitation_codes" {
  varchar_32_ code
  uuid household_id FK
  uuid created_by_user_id FK
  timestamp_with_time_zone created_at
  timestamp_with_time_zone expires_at
}
"public.chores" {
  uuid id
  uuid household_id FK
  varchar_120_ name
  varchar_1000_ description
  integer recurrence_days
  boolean requires_confirmation
  timestamp_with_time_zone created_at
}
"public.chore_participants" {
  uuid chore_id FK
  uuid user_id FK
  timestamp_with_time_zone joined_at
  boolean added_by_admin
}
"public.rotation_schedules" {
  uuid chore_id FK
  integer current_index
  integer current_cycle_number
  timestamp_with_time_zone cycle_started_at
  bigint version
}
"public.rotation_order" {
  uuid chore_id FK
  integer position
  uuid user_id FK
}
"public.chore_completions" {
  uuid id
  uuid chore_id FK
  uuid completed_by_user_id FK
  timestamp_with_time_zone completed_at
  varchar_20_ status
  uuid confirmed_by_user_id FK
  timestamp_with_time_zone confirmed_at
  bigint version
  integer cycle_number
}
"public.swap_requests" {
  uuid id
  uuid chore_id FK
  uuid initiator_user_id FK
  uuid receiver_user_id FK
  varchar_20_ status
  varchar_20_ swap_type
  integer cycle_number
  timestamp_with_time_zone created_at
  bigint version
}
"public.scheduled_swaps" {
  uuid id
  uuid chore_id FK
  uuid from_user_id FK
  uuid to_user_id FK
  integer cycle_number
  timestamp_with_time_zone created_at
}
"public.audit_log" {
  uuid id
  timestamp_with_time_zone occurred_at
  uuid user_id
  varchar_100_ action
  varchar_255_ method_name
  varchar_4000_ arguments
  varchar_4000_ result
  boolean success
  varchar_255_ error_type
  varchar_2000_ error_message
  bigint duration_ms
}
"public.image_analyses" {
  uuid id
  varchar_255_ file_name
  varchar_100_ content_type
  varchar_20_ photo_status
  varchar_20_ dominant_zone
  varchar_500_ summary
  varchar_8000_ suggestions_json
  varchar_100_ model
  boolean fallback
  bigint processing_time_ms
  timestamp_with_time_zone created_at
  uuid household_id FK
}
"public.refresh_tokens" {
  uuid id
  uuid user_id FK
  varchar_64_ token_hash
  timestamp_with_time_zone created_at
  timestamp_with_time_zone expires_at
  timestamp_with_time_zone revoked_at
}
```

---

> Generated by [tbls](https://github.com/k1LoW/tbls)
