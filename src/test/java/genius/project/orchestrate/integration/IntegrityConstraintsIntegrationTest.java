package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Перевіряє, що кожне нове CHECK-обмеження міграції {@code V7__integrity.sql} справді відхиляє
 * некоректний рядок на рівні PostgreSQL, а перейменоване обмеження ролі лишилось чинним.
 */
@IntegrationTest
class IntegrityConstraintsIntegrationTest extends IntegrationTestBase {

    @Test
    @DisplayName("chore_completions: CONFIRMED без підтверджувача відхиляється")
    void confirmedWithoutConfirmer_IsRejected() {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Сміття", true);

        assertThatThrownBy(() -> jdbc.sql(
                "insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status) "
                        + "values (?, ?, ?, current_timestamp, 'CONFIRMED')")
                .params(UUID.randomUUID(), chore, owner).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_chore_completions_confirmation");
    }

    @Test
    @DisplayName("chore_completions: PENDING із заповненим confirmed_at відхиляється")
    void pendingWithConfirmedAt_IsRejected() {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Сміття", true);

        assertThatThrownBy(() -> jdbc.sql(
                "insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status, "
                        + "confirmed_by_user_id, confirmed_at) "
                        + "values (?, ?, ?, current_timestamp, 'PENDING', ?, current_timestamp)")
                .params(UUID.randomUUID(), chore, owner, owner).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_chore_completions_confirmation");
    }

    @Test
    @DisplayName("membership_permissions: невідоме право відхиляється")
    void unknownPermission_IsRejected() {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);

        assertThatThrownBy(() -> jdbc.sql(
                "insert into membership_permissions (household_id, user_id, permission) values (?, ?, ?)")
                .params(household, owner, "SUPER_ADMIN").update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_membership_permissions_permission");
    }

    @Test
    @DisplayName("scheduled_swaps: від'ємний номер циклу відхиляється")
    void negativeCycleNumber_IsRejected() {
        Fixture fixture = twoParticipantFixture();

        assertThatThrownBy(() -> insertScheduledSwap(fixture, -1, fixture.other(), fixture.owner()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_scheduled_swaps_cycle_number");
    }

    @Test
    @DisplayName("scheduled_swaps: обмін із самим собою відхиляється")
    void selfSwap_IsRejected() {
        Fixture fixture = twoParticipantFixture();

        assertThatThrownBy(() -> insertScheduledSwap(fixture, 1, fixture.owner(), fixture.owner()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_scheduled_swaps_participants");
    }

    @Test
    @DisplayName("rotation_order: від'ємна позиція відхиляється")
    void negativeRotationPosition_IsRejected() {
        Fixture fixture = twoParticipantFixture();
        jdbc.sql("insert into rotation_schedules (chore_id, current_index, current_cycle_number, cycle_started_at) "
                        + "values (?, 0, 0, current_timestamp)")
                .params(fixture.chore()).update();

        assertThatThrownBy(() -> jdbc.sql(
                "insert into rotation_order (chore_id, position, user_id) values (?, -1, ?)")
                .params(fixture.chore(), fixture.owner()).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_rotation_order_position");
    }

    @Test
    @DisplayName("users: перейменоване обмеження chk_users_role далі відхиляє невідому роль")
    void unknownUserRole_IsRejectedByRenamedConstraint() {
        UUID owner = db.user("owner@example.com");

        assertThatThrownBy(() -> jdbc.sql("update users set role = 'SUPERUSER' where id = ?")
                .params(owner).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_users_role");
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private record Fixture(UUID household, UUID chore, UUID owner, UUID other) {}

    private Fixture twoParticipantFixture() {
        UUID owner = db.user("owner@example.com");
        UUID other = db.user("other@example.com");
        UUID household = db.household(owner);
        db.member(household, other, MembershipPermission.CONFIRM_COMPLETIONS);
        UUID chore = db.chore(household, "Сміття", false);
        return new Fixture(household, chore, owner, other);
    }

    private int insertScheduledSwap(Fixture fixture, int cycleNumber, UUID from, UUID to) {
        return jdbc.sql("insert into scheduled_swaps (id, chore_id, from_user_id, to_user_id, cycle_number, created_at) "
                        + "values (?, ?, ?, ?, ?, current_timestamp)")
                .params(UUID.randomUUID(), fixture.chore(), from, to, cycleNumber).update();
    }
}
