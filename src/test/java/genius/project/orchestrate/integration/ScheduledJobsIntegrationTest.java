package genius.project.orchestrate.integration;

import genius.project.orchestrate.chore.internal.ScheduledSwapCleanupJob;
import genius.project.orchestrate.household.internal.InvitationCodeCleanupJob;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class ScheduledJobsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private InvitationCodeCleanupJob invitationCodeCleanupJob;

    @Autowired
    private ScheduledSwapCleanupJob scheduledSwapCleanupJob;

    private UUID owner;

    @BeforeEach
    void setUp() {
        owner = db.user("owner@example.com");
    }

    @Test
    @DisplayName("InvitationCodeCleanup: видаляє лише коди, прострочені довше за 24 години")
    void invitationCodeCleanup_ShouldDeleteOnlyCodesExpiredLongAgo() {
        insertCode("LONG-EXPIRED", "- interval '2' day");
        insertCode("JUST-EXPIRED", "- interval '1' hour");
        insertCode("STILL-VALID", "+ interval '7' day");

        invitationCodeCleanupJob.purgeExpiredInvitationCodes();

        assertThat(db.count("invitation_codes", "code = ?", "LONG-EXPIRED")).isZero();
        assertThat(db.count("invitation_codes", "code = ?", "JUST-EXPIRED")).isOne();
        assertThat(db.count("invitation_codes", "code = ?", "STILL-VALID")).isOne();
    }

    @Test
    @DisplayName("InvitationCodeCleanup: пише запис у shedlock і пропускає повторний запуск, поки замок чинний")
    void invitationCodeCleanup_ShouldHoldLockAndSkipSecondRun() {
        insertCode("FIRST", "- interval '2' day");
        invitationCodeCleanupJob.purgeExpiredInvitationCodes();

        assertThat(db.count("shedlock", "name = ?", "InvitationCodeCleanup")).isOne();
        assertThat(db.count("invitation_codes", "code = ?", "FIRST")).isZero();

        insertCode("SECOND", "- interval '2' day");
        invitationCodeCleanupJob.purgeExpiredInvitationCodes();

        assertThat(db.count("invitation_codes", "code = ?", "SECOND")).isOne();
    }

    @Test
    @DisplayName("InvitationCodeCleanup: після спливу замка задача знову виконується")
    void invitationCodeCleanup_ShouldRunAgainAfterLockExpires() {
        insertCode("FIRST", "- interval '2' day");
        invitationCodeCleanupJob.purgeExpiredInvitationCodes();
        insertCode("SECOND", "- interval '2' day");
        jdbc.sql("update shedlock set lock_until = timestamp '2000-01-01 00:00:00' "
                        + "where name = 'InvitationCodeCleanup'")
                .update();

        invitationCodeCleanupJob.purgeExpiredInvitationCodes();

        assertThat(db.count("invitation_codes", "code = ?", "SECOND")).isZero();
    }

    @Test
    @DisplayName("ScheduledSwapCleanup: видаляє обміни минулих циклів і лишає поточний та майбутні")
    void scheduledSwapCleanup_ShouldDeleteSwapsOfPastCycles() {
        UUID other = db.user("other@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Посуд", false);
        jdbc.sql("insert into rotation_schedules (chore_id, current_index, current_cycle_number, cycle_started_at) "
                        + "values (?, 0, 3, current_timestamp)")
                .params(chore).update();
        for (int cycle = 1; cycle <= 4; cycle++) {
            insertSwap(chore, owner, other, cycle);
        }

        scheduledSwapCleanupJob.purgeExpiredScheduledSwaps();

        assertThat(db.count("scheduled_swaps", "chore_id = ? and cycle_number < 3", chore)).isZero();
        assertThat(db.count("scheduled_swaps", "chore_id = ? and cycle_number >= 3", chore)).isEqualTo(2);
        assertThat(db.count("shedlock", "name = ?", "ScheduledSwapCleanup")).isOne();
    }

    @Test
    @DisplayName("ScheduledSwapCleanup: обміни завдання без розкладу ротації не чіпає")
    void scheduledSwapCleanup_ShouldKeepSwapsOfChoreWithoutRotation() {
        UUID other = db.user("other@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Прибирання", false);
        insertSwap(chore, owner, other, 1);

        scheduledSwapCleanupJob.purgeExpiredScheduledSwaps();

        assertThat(db.count("scheduled_swaps", "chore_id = ?", chore)).isOne();
    }

    private void insertCode(String code, String expiresOffset) {
        UUID household = db.household(owner);
        jdbc.sql("insert into invitation_codes (code, household_id, created_by_user_id, created_at, expires_at) "
                        + "values (?, ?, ?, current_timestamp - interval '10' day, current_timestamp "
                        + expiresOffset + ")")
                .params(code, household, owner).update();
    }

    private void insertSwap(UUID chore, UUID from, UUID to, int cycle) {
        jdbc.sql("insert into scheduled_swaps (id, chore_id, from_user_id, to_user_id, cycle_number, created_at) "
                        + "values (?, ?, ?, ?, ?, current_timestamp)")
                .params(UUID.randomUUID(), chore, from, to, cycle).update();
    }
}
