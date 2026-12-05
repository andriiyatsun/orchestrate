-- Orchestrate — V12__users_deleted_at.sql
--
-- Видалення користувача — це анонімізація, а не фізичне видалення: історія виконань, обмінів і
-- статистика мають лишатися. Тому додається позначка deleted_at, а хеш пароля очищається.
-- Колонка password_hash уже NULL-дозволена з V2, тому обмеження знімати не потрібно.

ALTER TABLE users ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

-- Вибірка активних користувачів (listUsers) не має читати видалених.
CREATE INDEX idx_users_deleted_at ON users (deleted_at);