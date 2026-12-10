# public.chore_completions

## Description

Відмітки про виконання обов'язків та їх підтвердження. Один рядок означає одну відмітку.

## Columns

| Name | Type | Default | Nullable | Children | Parents | Comment |
| ---- | ---- | ------- | -------- | -------- | ------- | ------- |
| id | uuid |  | false |  |  | Унікальний номер відмітки (UUID). |
| chore_id | uuid |  | false |  | [public.chores](public.chores.md) | Обов'язок, який виконано. Якщо обов'язок видалити, його відмітки видаляються разом з ним. |
| completed_by_user_id | uuid |  | false |  | [public.users](public.users.md) | Хто виконав. Поки відмітка існує, цього користувача видалити з бази не вдасться. |
| completed_at | timestamp with time zone |  | false |  |  | Дата й час, коли виконавець відмітив виконання. |
| status | varchar(20) |  | false |  |  | Стан відмітки. NOT_REQUIRED (підтвердження не потрібне), PENDING (чекає підтвердження), CONFIRMED (підтверджено), REJECTED (відхилено). |
| confirmed_by_user_id | uuid |  | true |  | [public.users](public.users.md) | Хто підтвердив або відхилив. Заповнене тільки в статусах CONFIRMED і REJECTED, в інших статусах порожнє. Поки відмітка існує, цього користувача видалити з бази не вдасться. |
| confirmed_at | timestamp with time zone |  | true |  |  | Дата й час підтвердження або відхилення. Заповнене тільки в статусах CONFIRMED і REJECTED, в інших статусах порожнє. |
| version | bigint | 0 | false |  |  | Лічильник змін рядка. Збільшується на 1 при кожній зміні. Якщо двоє одночасно змінюють цей рядок, друга зміна відхиляється, бо її значення version уже застаріло. |
| cycle_number | integer |  | true |  |  | Номер циклу черги, у якому відмічено виконання. Не може бути від'ємним. Порожнє в рядках, створених до міграції V8, бо тоді номер циклу не зберігався і відновити його неможливо. |

## Constraints

| Name | Type | Definition | Comment |
| ---- | ---- | ---------- | ------- |
| chk_chore_completions_confirmation | CHECK | CHECK (((((status)::text = ANY ((ARRAY['CONFIRMED'::character varying, 'REJECTED'::character varying])::text[])) AND (confirmed_by_user_id IS NOT NULL) AND (confirmed_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'NOT_REQUIRED'::character varying])::text[])) AND (confirmed_by_user_id IS NULL) AND (confirmed_at IS NULL)))) | Якщо status дорівнює CONFIRMED або REJECTED, колонки confirmed_by_user_id і confirmed_at обидві заповнені. Якщо status дорівнює PENDING або NOT_REQUIRED, обидві порожні. Інші комбінації база не приймає. |
| chk_chore_completions_cycle_number | CHECK | CHECK ((cycle_number >= 0)) | Колонка cycle_number не може бути менше 0. |
| chk_chore_completions_status | CHECK | CHECK (((status)::text = ANY ((ARRAY['NOT_REQUIRED'::character varying, 'PENDING'::character varying, 'CONFIRMED'::character varying, 'REJECTED'::character varying])::text[]))) | Колонка status приймає тільки NOT_REQUIRED, PENDING, CONFIRMED або REJECTED. |
| fk_chore_completions_confirmer | FOREIGN KEY | FOREIGN KEY (confirmed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT | Зв'язує відмітку з тим, хто підтвердив або відхилив. Цього користувача видалити не можна, поки існує відмітка. |
| fk_chore_completions_executor | FOREIGN KEY | FOREIGN KEY (completed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT | Зв'язує відмітку з тим, хто виконав. Цього користувача видалити не можна, поки існує відмітка. |
| fk_chore_completions_chore | FOREIGN KEY | FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE | Зв'язує відмітку з обов'язком. Видалення обов'язку видаляє й усі його відмітки. |
| pk_chore_completions | PRIMARY KEY | PRIMARY KEY (id) | Первинний ключ по колонці id. Дві відмітки не можуть мати однаковий id. |

## Indexes

| Name | Definition | Comment |
| ---- | ---------- | ------- |
| pk_chore_completions | CREATE UNIQUE INDEX pk_chore_completions ON public.chore_completions USING btree (id) | Індекс первинного ключа, PostgreSQL створює його сам. Прискорює пошук відмітки за id, наприклад під час підтвердження. |
| idx_chore_completions_chore | CREATE INDEX idx_chore_completions_chore ON public.chore_completions USING btree (chore_id) | Прискорює пошук усіх відміток одного обов'язку. |
| idx_chore_completions_status_completed_at | CREATE INDEX idx_chore_completions_status_completed_at ON public.chore_completions USING btree (status, completed_at) | Прискорює пошук відміток за статусом і часом виконання, наприклад відміток зі статусом PENDING, які чекають підтвердження давно. Цим користуються нагадування про непідтверджені виконання і список виконань. |
| uq_chore_completions_chore_cycle | CREATE UNIQUE INDEX uq_chore_completions_chore_cycle ON public.chore_completions USING btree (chore_id, cycle_number) WHERE ((status)::text <> 'REJECTED'::text) | Забороняє мати в одному циклі одного обов'язку дві відмітки, якщо жодна з них не REJECTED. Відхилена відмітка не заважає відмітити виконання ще раз у тому самому циклі. Рядки з порожнім cycle_number (створені до V8) цією перевіркою не охоплюються. |

## Relations

```mermaid
erDiagram

"public.chore_completions" }o--|| "public.chores" : "FOREIGN KEY (chore_id) REFERENCES chores(id) ON DELETE CASCADE"
"public.chore_completions" }o--|| "public.users" : "FOREIGN KEY (completed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"
"public.chore_completions" }o--o| "public.users" : "FOREIGN KEY (confirmed_by_user_id) REFERENCES users(id) ON DELETE RESTRICT"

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
