-- Orchestrate — V7__integrity.sql
--
-- Цілісність даних і захист від одночасних змін.
-- 1. Оптимістичне блокування: колонка version у трьох таблицях, зміни яких ідуть за схемою
--    «прочитати → перевірити → записати». Наявні рядки отримують version = 0.
-- 2. Жорсткіші CHECK-обмеження та індекс для вибірок за статусом і часом виконання.
-- 3. Перейменування ck_users_role у chk_users_role згідно з префіксами проєкту.
-- Міграція не змінює і не видаляє дані: якщо наявні рядки порушують нові обмеження, вона падає.

-- 1. ОПТИМІСТИЧНЕ БЛОКУВАННЯ

ALTER TABLE rotation_schedules ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE swap_requests ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE chore_completions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- 2. ПІДТВЕРДЖЕННЯ ВИКОНАННЯ
-- Попереднє обмеження вимагало лише узгодженості пари confirmed_by_user_id / confirmed_at
-- і дозволяло, наприклад, CONFIRMED без підтверджувача. Нове прив'язує пару до статусу.

ALTER TABLE chore_completions DROP CONSTRAINT chk_chore_completions_confirmation;
ALTER TABLE chore_completions ADD CONSTRAINT chk_chore_completions_confirmation
    CHECK (
        (status IN ('CONFIRMED', 'REJECTED')
            AND confirmed_by_user_id IS NOT NULL
            AND confirmed_at IS NOT NULL)
        OR (status IN ('PENDING', 'NOT_REQUIRED')
            AND confirmed_by_user_id IS NULL
            AND confirmed_at IS NULL)
    );

-- 3. ПРАВА УЧАСНИКА ДОМУ
-- Значення мусять збігатися з enum MembershipPermission.

ALTER TABLE membership_permissions ADD CONSTRAINT chk_membership_permissions_permission
    CHECK (permission IN ('MANAGE_CHORES', 'CONFIRM_COMPLETIONS', 'INVITE_MEMBERS', 'MANAGE_MEMBERS'));

-- 4. ВІДКЛАДЕНІ ОБМІНИ
-- Номер циклу не може бути від'ємним, а обмін — це завжди двоє різних людей.

ALTER TABLE scheduled_swaps ADD CONSTRAINT chk_scheduled_swaps_cycle_number
    CHECK (cycle_number >= 0);
ALTER TABLE scheduled_swaps ADD CONSTRAINT chk_scheduled_swaps_participants
    CHECK (from_user_id <> to_user_id);

-- 5. ПОРЯДОК РОТАЦІЇ

ALTER TABLE rotation_order ADD CONSTRAINT chk_rotation_order_position
    CHECK (position >= 0);

-- 6. ІНДЕКС
-- Під вибірку непідтверджених виконань за статусом і часом завершення
-- (нагадування PendingCompletionReminderJob і список виконань).

CREATE INDEX idx_chore_completions_status_completed_at
    ON chore_completions (status, completed_at);

-- 7. ПЕРЕЙМЕНУВАННЯ
-- ck_users_role створено у V3; префікс проєкту для CHECK-обмежень — chk_.

ALTER TABLE users RENAME CONSTRAINT ck_users_role TO chk_users_role;
