-- Orchestrate — V11__assign_participants_permission.sql
--
-- Нове право ASSIGN_PARTICIPANTS: ручне додавання мешканця до групи виконання обов'язку.
-- Раніше цю дію дозволяло MANAGE_CHORES, тому кожному членству з MANAGE_CHORES нове право
-- додається, щоб поведінка наявних користувачів не змінилась. Новим мешканцям право не дається:
-- його видає власник або адміністратор із правом MANAGE_MEMBERS.

ALTER TABLE membership_permissions DROP CONSTRAINT chk_membership_permissions_permission;

-- Порядок значень відповідає enum MembershipPermission.
ALTER TABLE membership_permissions ADD CONSTRAINT chk_membership_permissions_permission
    CHECK (permission IN ('MANAGE_CHORES', 'CONFIRM_COMPLETIONS', 'ASSIGN_PARTICIPANTS',
                          'INVITE_MEMBERS', 'MANAGE_MEMBERS'));

-- Успадкування нового права від MANAGE_CHORES для наявних членств.
INSERT INTO membership_permissions (household_id, user_id, permission)
SELECT existing.household_id, existing.user_id, 'ASSIGN_PARTICIPANTS'
FROM membership_permissions existing
WHERE existing.permission = 'MANAGE_CHORES'
  AND NOT EXISTS (
      SELECT 1
      FROM membership_permissions assigned
      WHERE assigned.household_id = existing.household_id
        AND assigned.user_id = existing.user_id
        AND assigned.permission = 'ASSIGN_PARTICIPANTS'
  );