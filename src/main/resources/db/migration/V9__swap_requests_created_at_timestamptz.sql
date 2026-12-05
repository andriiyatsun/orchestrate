-- Orchestrate — V9__swap_requests_created_at_timestamptz.sql
--
-- Момент створення запиту на обмін зберігається з часовою зоною, як і решта часових колонок схеми.
-- Наявні значення записані без зони і трактуються як UTC (узгоджено): USING ... AT TIME ZONE 'UTC'
-- перетворює локальне значення на момент часу в UTC. Результат не залежить від поточної
-- часової зони сесії, бо зона вказана явно.

ALTER TABLE swap_requests
    ALTER COLUMN created_at TYPE TIMESTAMP WITH TIME ZONE
        USING created_at AT TIME ZONE 'UTC';
