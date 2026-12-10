# public.swap_requests

## Description

Запити на обмін чергою. Одна людина пропонує іншій помінятися чергою на обов'язок.

## Columns

| Name | Type | Default | Nullable | Children | Parents | Comment |
| ---- | ---- | ------- | -------- | -------- | ------- | ------- |
| id | uuid |  | false |  |  | Унікальний номер запиту (UUID). |
| chore_id | uuid |  | false |  | [public.chores](public.chores.md) | Обов'язок, чергою на який міняються. Якщо обов'язок видалити, його запити видаляються разом з ним. |
| initiator_user_id | uuid |  | false |  | [public.users](public.users.md) | Хто пропонує обмін. Поки запит існує, цього користувача видалити з бази не вдасться. |
| receiver_user_id | uuid |  | false |  | [public.users](public.users.md) | Кому пропонують обмін. Поки запит існує, цього користувача видалити з бази не вдасться. |
| status | varchar(20) |  | false |  |  | PENDING (чекає відповіді), ACCEPTED (прийнято) або REJECTED (відхилено). |
| swap_type | varchar(20) |  | false |  |  | PERMANENT (обмін назавжди) або TEMPORARY (обмін лише на один цикл). |
| cycle_number | integer |  | true |  |  | Номер циклу, у якому діє тимчасовий обмін. Заповнене тільки для TEMPORARY, для PERMANENT порожнє. |
| created_at | timestamp with time zone |  | false |  |  | Дата й час створення запиту. З міграції V9 зберігається з часовою зоною. Значення, записані раніше без зони, вважаються UTC. |
| version | bigint | 0 | false |  |  | Лічильник змін рядка. Збільшується на 1 при кожній зміні. Якщо двоє одночасно змінюють цей рядок, друга зміна відхиляється, бо її значення version уже застаріло. |

## Constraints

| Name | Type | Definition | Comment |
| ---- | ---- | ---------- | ------- |
| chk_swap_requests_cycle_number | CHECK | CHECK (((((swap_type)::text = 'TEMPORARY'::text) AND (cycle_number IS NOT NULL)) OR (((swap_type)::text = 'PERMANENT'::text) AND (cycle_number IS NULL)))) | Для TEMPORARY колонка cycle_number обов'язкова, для PERMANENT вона має бути порожньою. |
| chk_swap_requests_initiator_receiver | CHECK | CHECK ((initiator_user_id <> receiver_user_id)) | initiator_user_id і receiver_user_id мають бути різними людьми. Пропонувати обмін самому собі не можна. |
| chk_swap_requests_status | CHECK | CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACCEPTED'::character varying, 'REJECTED'::character varying])::text[]))) | Колонка status приймає тільки PENDING, ACCEPTED або REJECTED. |
| chk_swap_requests_swap_type | CHECK | CHECK (((swap_type)::text = ANY ((ARRAY['PERMANENT'::character varying, 'TEMPORARY'::character varying])::text[]))) | Колонка swap_type приймає тільки PERMANENT або TEMPORARY. |
| fk_swap_requests_initiator | FOREIGN KEY | FOREIGN KEY (initiator_user_id) REFERENCES users(id) ON DELETE RESTRICT | Зв'язує запит з тим, хто його створив. Цього користувача видалити не можна, поки існує запит. |
| fk_swap_requests_receiver | FOREIGN KEY | FOREIGN KEY (receiver_user_id) REFERENCES users(id) ON DELETE RESTRICT | Зв'язує запит з тим, кому він адресований. Цього користувача видалити не можна, поки існує запит. |
| fk_swap_requests_chore | FOREIGN KEY | FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE | Зв'язує запит з обов'язком. Видалення обов'язку видаляє й усі його запити. |
| pk_swap_requests | PRIMARY KEY | PRIMARY KEY (id) | Первинний ключ по колонці id. Два запити не можуть мати однаковий id. |

## Indexes

| Name | Definition | Comment |
| ---- | ---------- | ------- |
| pk_swap_requests | CREATE UNIQUE INDEX pk_swap_requests ON public.swap_requests USING btree (id) | Індекс первинного ключа, PostgreSQL створює його сам. Прискорює пошук запиту за id, наприклад коли отримувач приймає чи відхиляє його. |
| idx_swap_requests_chore | CREATE INDEX idx_swap_requests_chore ON public.swap_requests USING btree (chore_id) | Прискорює пошук усіх запитів на обмін одного обов'язку. |
| idx_swap_requests_pending | CREATE INDEX idx_swap_requests_pending ON public.swap_requests USING btree (chore_id, initiator_user_id, receiver_user_id, status) | Прискорює пошук запиту за обов'язком, ініціатором, отримувачем і статусом. Потрібен, щоб швидко перевіряти, чи такий запит уже існує. |

## Relations

```mermaid
erDiagram

"public.swap_requests" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (initiator_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.swap_requests" }o--|| "public.users" : "FOREIGN KEY (receiver_user_id) REFERENCES users(id) ON DELETE RESTRICT"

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
"public.chores" {
  uuid id
  uuid household_id FK
  varchar_120_ name
  varchar_1000_ description
  integer recurrence_days
  boolean requires_confirmation
  timestamp_with_time_zone created_at
}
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
```

---

> Generated by [tbls](https://github.com/k1LoW/tbls)
