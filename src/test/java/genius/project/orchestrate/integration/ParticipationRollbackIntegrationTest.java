package genius.project.orchestrate.integration;

import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що помилка в слухачі події про вихід учасника відкочує видалення членства: транзакція
 * видалення і прибирання даних мають бути однією операцією.
 */
@IntegrationTest
class ParticipationRollbackIntegrationTest extends IntegrationTestBase {

    @MockitoBean
    private ScheduledSwapRepository scheduledSwapRepository;

    private UUID bob;
    private UUID household;
    private UUID chore;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        UUID alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        chore = db.chore(household, "Сміття", false);
        bobToken = login("bob@example.com");
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), bobToken)
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("помилка прибирання в слухачі відкочує видалення членства")
    void listenerFailure_RollsBackMembershipRemoval() throws Exception {
        doThrow(new IllegalStateException("cleanup failed"))
                .when(scheduledSwapRepository).deleteInvolving(any(), any());

        call(delete("/api/v1/households/{h}/members/{u}", household, bob), bobToken)
                .andExpect(status().isInternalServerError());

        assertThat(db.count("memberships", "household_id = ? and user_id = ?", household, bob)).isEqualTo(1);
        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, bob)).isEqualTo(1);
    }
}