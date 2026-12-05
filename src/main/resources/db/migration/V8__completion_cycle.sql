-- Orchestrate — V8__completion_cycle.sql
--
-- Один цикл ротації — щонайбільше одне виконання, яке не відхилено.
-- cycle_number: номер циклу, у якому відмічено виконання. Колонка nullable: для рядків, створених
-- до цієї міграції, номер не відновлюється (він у БД не зберігався), тому старі виконання
-- лишаються з NULL і не беруть участі в обмеженні унікальності.
-- Частковий унікальний індекс дозволяє повторно відмітити виконання в тому самому циклі після
-- REJECTED, але не дає створити два PENDING/CONFIRMED/NOT_REQUIRED для одного циклу.

ALTER TABLE chore_completions ADD COLUMN cycle_number INT;

ALTER TABLE chore_completions ADD CONSTRAINT chk_chore_completions_cycle_number
    CHECK (cycle_number >= 0);

CREATE UNIQUE INDEX uq_chore_completions_chore_cycle
    ON chore_completions (chore_id, cycle_number)
    WHERE status <> 'REJECTED';
