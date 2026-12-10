# public.users

## Description

Акаунти користувачів. Тут лежить пошта, хеш пароля, роль і ознака анонімізації акаунта. Рядки користувачів з бази не видаляються, а анонімізуються, бо на них посилається історія виконань і обмінів.

## Columns

| Name | Type | Default | Nullable | Children | Parents | Comment |
| ---- | ---- | ------- | -------- | -------- | ------- | ------- |
| id | uuid |  | false | [public.households](public.households.md) [public.memberships](public.memberships.md) [public.invitation_codes](public.invitation_codes.md) [public.chore_participants](public.chore_participants.md) [public.rotation_order](public.rotation_order.md) [public.chore_completions](public.chore_completions.md) [public.swap_requests](public.swap_requests.md) [public.scheduled_swaps](public.scheduled_swaps.md) [public.refresh_tokens](public.refresh_tokens.md) |  | Унікальний номер користувача (UUID). Створює застосунок. |
| display_name | varchar(100) |  | false |  |  | Ім'я, яке бачать інші користувачі, до 100 символів. |
| email | varchar(254) |  | false |  |  | Пошта, за якою користувач входить, до 254 символів. У двох користувачів не може бути однакової пошти. Зберігається малими літерами. |
| created_at | timestamp with time zone |  | false |  |  | Дата й час реєстрації. |
| password_hash | varchar(255) |  | true |  |  | Хеш пароля (алгоритм Argon2id). Сам пароль не зберігається. Порожнє значення означає акаунт без пароля, з ним увійти неможливо. |
| enabled | boolean | true | false |  |  | TRUE, якщо користувач може входити, FALSE, якщо вхід заблоковано. За замовчуванням TRUE. |
| role | varchar(20) | 'USER'::character varying | false |  |  | USER (звичайний користувач) або ADMIN (адміністратор системи). За замовчуванням USER. |
| deleted_at | timestamp with time zone |  | true |  |  | Дата й час, коли акаунт анонімізовано. Порожнє значення означає активного користувача. |

## Constraints

| Name | Type | Definition | Comment |
| ---- | ---- | ---------- | ------- |
| chk_users_role | CHECK | CHECK (((role)::text = ANY ((ARRAY['USER'::character varying, 'ADMIN'::character varying])::text[]))) | Колонка role приймає тільки USER або ADMIN. |
| pk_users | PRIMARY KEY | PRIMARY KEY (id) | Первинний ключ по колонці id. Два користувачі не можуть мати однаковий id, і id не може бути порожнім. |
| uq_users_email | UNIQUE | UNIQUE (email) | Забороняє двом користувачам мати однакову пошту. |

## Indexes

| Name | Definition | Comment |
| ---- | ---------- | ------- |
| pk_users | CREATE UNIQUE INDEX pk_users ON public.users USING btree (id) | Індекс первинного ключа, PostgreSQL створює його сам. Прискорює пошук користувача за id. |
| uq_users_email | CREATE UNIQUE INDEX uq_users_email ON public.users USING btree (email) | Індекс, який PostgreSQL створює сам для обмеження uq_users_email. Прискорює пошук користувача за поштою під час входу. |
| idx_users_deleted_at | CREATE INDEX idx_users_deleted_at ON public.users USING btree (deleted_at) | Прискорює пошук активних користувачів, тобто тих, у кого deleted_at порожнє. |

## Relations

```mermaid
erDiagram

"public.households" }o--|| "public.users" : "FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.memberships" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.invitation_codes" }o--|| "public.users" : "FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.chore_participants" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.rotation_order" }o--|| "public.users" : "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE"
"public.chore_completions" }o--o| "public.users" : "FOREIGN KEY (confirmed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.chore_completions" }o--|| "public.users" : "FOREIGN KEY (completed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (initiator_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (receiver_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.scheduled_swaps" }o--|| "public.users" : "FOREIGN KEY (from_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.scheduled_swaps" }o--|| "public.users" : "FOREIGN KEY (to_user_id) REFERENCES users(id) ON DELETE RESTRICT"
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
"public.invitation_codes" {
  varchar_32_ code
  uuid household_id FK
  uuid created_by_user_id FK
  timestamp_with_time_zone created_at
  timestamp_with_time_zone expires_at
}
"public.chore_participants" {
  uuid chore_id FK
  uuid user_id FK
  timestamp_with_time_zone joined_at
  boolean added_by_admin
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
