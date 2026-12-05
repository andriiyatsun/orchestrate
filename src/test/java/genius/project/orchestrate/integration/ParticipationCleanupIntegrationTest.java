package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє цілісність участі: у ротацію входить лише учасник дому, а вихід або видалення учасника
 * прибирає його з усіх ротацій дому, відкладених обмінів і незавершених запитів на обмін.
 */
@IntegrationTest
class ParticipationCleanupIntegrationTest extends IntegrationTestBase {

    private static final String CHORE_PARTICIPANTS = "/api/v1/households/{h}/chores/{c}/participants";
    private static final String HOUSEHOLD_MEMBERS = "/api/v1/households/{h}/members/{u}";
    private static final String SWAPS = "/api/v1/households/{h}/chores/{c}/swap-requests";

    private UUID alice;
    private UUID bob;
    private UUID carol;
    private UUID household;
    private UUID chore;
    private String aliceToken;
    private String bobToken;
    private String carolToken;

    @BeforeEach
    void setUp() throws Exception {
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        carol = db.user("carol@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        db.member(household, carol, MembershipPermission.CONFIRM_COMPLETIONS);
        chore = db.chore(household, "Сміття", true);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
        carolToken = login("carol@example.com");
        // Порядок ротації [Bob, Alice, Carol]: відповідальний — Bob, цикл 1.
        join(bobToken);
        join(aliceToken);
        join(carolToken);
    }

    @Test
    @DisplayName("вихід поточного відповідального прибирає його знідду з ротації, обмінів і запитів")
    void leavingResponsible_IsRemovedEverywhere() throws Exception {
        // Відкладений обмін циклу 2 з Bob: базовий відповідальний циклу 2 — Alice.
        String temporary = createRequest(aliceToken, bob, "TEMPORARY", 2);
        call(patch(SWAPS + "/{id}", household, chore, temporary), bobToken, """
                {"status":"ACCEPTED"}
                """).andExpect(status().isOk());
        // Незавершений запит на обмін, де Bob є ініціатором.
        String pending = createRequest(bobToken, carol, "PERMANENT", null);

        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, bob)).isEqualTo(1);
        assertThat(db.count("scheduled_swaps", "chore_id = ? and (from_user_id = ? or to_user_id = ?)", chore, bob, bob)).isEqualTo(1);

        call(delete(HOUSEHOLD_MEMBERS, household, bob), bobToken).andExpect(status().isNoContent());

        assertThat(db.count("memberships", "household_id = ? and user_id = ?", household, bob)).isZero();
        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.count("rotation_order", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.count("scheduled_swaps", "chore_id = ? and (from_user_id = ? or to_user_id = ?)", chore, bob, bob)).isZero();
        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'REJECTED'", pending))
                .isEqualTo(1);
        // Bob був відповідальним на позиції 0, тому відповідальним стає наступний учасник — Alice,
        // а цикл збільшується.
        assertThat(db.count("rotation_order", "chore_id = ? and position = 0 and user_id = ?", chore, alice))
                .isEqualTo(1);
        assertThat(db.count("rotation_schedules",
                "chore_id = ? and current_index = 0 and current_cycle_number = 2", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("видалення учасника власником прибирає його так само")
    void removingMemberByOwner_CleansUp() throws Exception {
        call(delete(HOUSEHOLD_MEMBERS, household, bob), aliceToken).andExpect(status().isNoContent());

        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.count("rotation_order", "chore_id = ? and user_id = ?", chore, bob)).isZero();
        assertThat(db.count("rotation_schedules", "chore_id = ? and current_cycle_number = 2", chore))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("вихід останнього учасника лишає групу порожньою")
    void lastParticipantLeaves_LeavesEmptyGroup() throws Exception {
        call(delete(CHORE_PARTICIPANTS + "/{u}", household, chore, alice), aliceToken)
                .andExpect(status().isNoContent());
        call(delete(CHORE_PARTICIPANTS + "/{u}", household, chore, carol), carolToken)
                .andExpect(status().isNoContent());

        call(delete(HOUSEHOLD_MEMBERS, household, bob), bobToken).andExpect(status().isNoContent());

        assertThat(db.count("chore_participants", "chore_id = ?", chore)).isZero();
        assertThat(db.count("rotation_order", "chore_id = ?", chore)).isZero();
        call(get("/api/v1/households/{h}/chores/{id}/assignment", household, chore), aliceToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NO_ACTIVE_ASSIGNMENT"));
    }

    @Test
    @DisplayName("учасник дому приєднується до ротації, не-член дому — ні")
    void onlyHouseholdMemberCanJoin() throws Exception {
        UUID stranger = db.user("stranger@example.com");
        String strangerToken = login("stranger@example.com");

        call(post(CHORE_PARTICIPANTS, household, chore), strangerToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_HOUSEHOLD_MEMBER"));

        UUID choreTwo = db.chore(household, "Пил", false);
        call(post(CHORE_PARTICIPANTS, household, choreTwo), bobToken)
                .andExpect(status().isCreated());
        assertThat(db.count("chore_participants", "chore_id = ? and user_id = ?", choreTwo, bob))
                .isEqualTo(1);
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private void join(String token) throws Exception {
        call(post(CHORE_PARTICIPANTS, household, chore), token).andExpect(status().isCreated());
    }


    private String createRequest(String token, UUID receiver, String swapType, Integer cycleNumber) throws Exception {
        String body = cycleNumber == null
                ? call(post(SWAPS, household, chore), token, """
                        {"receiverUserId":"%s","swapType":"%s"}
                        """.formatted(receiver, swapType))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
                : call(post(SWAPS, household, chore), token, """
                        {"receiverUserId":"%s","swapType":"%s","cycleNumber":%d}
                        """.formatted(receiver, swapType, cycleNumber))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}