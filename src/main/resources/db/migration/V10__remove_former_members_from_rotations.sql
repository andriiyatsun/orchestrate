-- Orchestrate — V10__remove_former_members_from_rotations.sql
--
-- Разова очистка даних — узгоджений виняток із принципу «не виправляти дані автоматично».
-- Користувач, який більше не є учасником дому, не має лишатися в ротації обов'язків цього дому:
-- інакше він залишається відповідальним і ротація зупиняється.
--
-- Міграція не змінює cycle_number, працює лише з зачепленими обов'язками і нічого не робить
-- на порожній базі.

-- 1. Зачеплені обов'язки та колишні учасники.
-- Колишній учасник — рядок chore_participants, для якого немає членства в домі цього обов'язку.

CREATE TEMP TABLE tmp_former_member_chores AS
SELECT DISTINCT cp.chore_id
FROM chore_participants cp
JOIN chores c ON c.id = cp.chore_id
WHERE NOT EXISTS (
    SELECT 1
    FROM memberships m
    WHERE m.household_id = c.household_id
      AND m.user_id = cp.user_id
);

CREATE TEMP TABLE tmp_removed_participants AS
SELECT cp.chore_id, cp.user_id
FROM chore_participants cp
JOIN chores c ON c.id = cp.chore_id
WHERE NOT EXISTS (
    SELECT 1
    FROM memberships m
    WHERE m.household_id = c.household_id
      AND m.user_id = cp.user_id
);

-- 2. Знімок порядку ротації до видалення: потрібен, щоб зберегти того самого відповідального.

CREATE TEMP TABLE tmp_rotation_snapshot AS
SELECT ro.chore_id, ro.position AS old_position, ro.user_id
FROM rotation_order ro
JOIN tmp_former_member_chores t ON t.chore_id = ro.chore_id;

-- 3. Видалення колишніх учасників зі складу групи та з порядку ротації.

DELETE FROM chore_participants cp
USING tmp_removed_participants r
WHERE cp.chore_id = r.chore_id
  AND cp.user_id = r.user_id;

DELETE FROM rotation_order ro
USING tmp_removed_participants r
WHERE ro.chore_id = r.chore_id
  AND ro.user_id = r.user_id;

-- 4. Перенумерація позицій 0..n-1 зі збереженням відносного порядку.
-- Спершу позиції зсуваються великим зсувом, щоб не зіткнутися з первинним ключем (chore_id, position)
-- під час самого перерахунку.

UPDATE rotation_order ro
SET position = ro.position + 1000000
WHERE ro.chore_id IN (SELECT chore_id FROM tmp_former_member_chores);

UPDATE rotation_order ro
SET position = ranked.new_position
FROM (
    SELECT chore_id,
           position,
           row_number() OVER (PARTITION BY chore_id ORDER BY position) - 1 AS new_position
    FROM rotation_order
    WHERE chore_id IN (SELECT chore_id FROM tmp_former_member_chores)
) ranked
WHERE ro.chore_id = ranked.chore_id
  AND ro.position = ranked.position;

-- 5. Новий current_index:
--    - відповідальний лишився учасником — його нова позиція;
--    - відповідального видалено — перший наступний за ним у старому порядку (циклічно);
--    - нікого не лишилось — 0.

CREATE TEMP TABLE tmp_new_index AS
WITH current_state AS (
    SELECT rs.chore_id,
           rs.current_index,
           (SELECT s.user_id
              FROM tmp_rotation_snapshot s
             WHERE s.chore_id = rs.chore_id
               AND s.old_position = rs.current_index) AS responsible
    FROM rotation_schedules rs
    WHERE rs.chore_id IN (SELECT chore_id FROM tmp_former_member_chores)
),
remaining AS (
    SELECT s.chore_id,
           s.old_position,
           s.user_id,
           row_number() OVER (PARTITION BY s.chore_id ORDER BY s.old_position) - 1 AS new_position
    FROM tmp_rotation_snapshot s
    WHERE NOT EXISTS (
        SELECT 1
        FROM tmp_removed_participants r
        WHERE r.chore_id = s.chore_id
          AND r.user_id = s.user_id
    )
)
SELECT c.chore_id,
       COALESCE(
           (SELECT r.new_position
              FROM remaining r
             WHERE r.chore_id = c.chore_id
               AND r.user_id = c.responsible),
           (SELECT MIN(r.new_position)
              FROM remaining r
             WHERE r.chore_id = c.chore_id
               AND r.old_position > c.current_index),
           (SELECT MIN(r.new_position)
              FROM remaining r
             WHERE r.chore_id = c.chore_id),
           0
       ) AS new_index
FROM current_state c;

UPDATE rotation_schedules rs
SET current_index = ni.new_index,
    version = rs.version + 1
FROM tmp_new_index ni
WHERE rs.chore_id = ni.chore_id;

-- 6. Відкладені обміни з колишнім учасником більше не мають сенсу.

DELETE FROM scheduled_swaps ss
USING tmp_removed_participants r
WHERE ss.chore_id = r.chore_id
  AND (ss.from_user_id = r.user_id OR ss.to_user_id = r.user_id);

-- 7. Незавершені запити на обмін колишнього учасника відхиляються.

UPDATE swap_requests sr
SET status = 'REJECTED',
    version = sr.version + 1
FROM tmp_removed_participants r
WHERE sr.chore_id = r.chore_id
  AND sr.status = 'PENDING'
  AND (sr.initiator_user_id = r.user_id OR sr.receiver_user_id = r.user_id);

-- 8. Прибирання тимчасових таблиць.

DROP TABLE tmp_new_index;
DROP TABLE tmp_rotation_snapshot;
DROP TABLE tmp_removed_participants;
DROP TABLE tmp_former_member_chores;