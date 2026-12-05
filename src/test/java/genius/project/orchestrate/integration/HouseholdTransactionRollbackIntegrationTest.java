package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що багатокрокові операції домогосподарства атомарні: збій на другому кроці не лишає
 * напівзбережених даних.
 */
@IntegrationTest
class HouseholdTransactionRollbackIntegrationTest extends IntegrationTestBase {

    @MockitoBean
    private MembershipRepository membershipRepository;

    private UUID alice;
    private UUID bob;
    private String aliceToken;

    @BeforeEach
    void setUp() throws Exception {
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        aliceToken = login("alice@example.com");
    }

    @Test
    @DisplayName("збій на збереженні членства власника відкочує створення дому")
    void createHouseholdRollsBack() throws Exception {
        doThrow(new IllegalStateException("membership save failed"))
                .when(membershipRepository).save(any());

        call(post("/api/v1/households"), aliceToken, """
                {"name":"Дім, який не мав з'явитись"}
                """).andExpect(status().isInternalServerError());

        assertThat(db.count("households", "name = ?", "Дім, який не мав з'явитись")).isZero();
    }

    @Test
    @DisplayName("збій на оновленні прав нового власника відкочує передачу власності")
    void transferOwnershipRollsBack() throws Exception {
        UUID household = db.household(alice);
        db.member(household, bob);
        lenient().when(membershipRepository.find(household, bob))
                .thenReturn(Optional.of(new Membership(household, bob, Set.of(), Instant.now())));
        doThrow(new IllegalStateException("membership save failed"))
                .when(membershipRepository).save(any());

        call(post("/api/v1/households/{id}/ownership-transfer", household), aliceToken, """
                {"newOwnerUserId":"%s"}
                """.formatted(bob)).andExpect(status().isInternalServerError());

        assertThat(db.text("select owner_id::text from households where id = cast(? as uuid)", household))
                .isEqualTo(alice.toString());
    }
}