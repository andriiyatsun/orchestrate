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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє правила обміну чергою: постійний обмін негайно передає відповідальність, тимчасовий
 * замінює відповідального лише у своєму циклі, а запити, які нічого не змінюють або конфліктують
 * з наявними, відхиляються.
 */
@IntegrationTest
class SwapRulesIntegrationTest extends IntegrationTestBase {

    private static final String SWAPS = "/api/v1/households/{h}/chores/{c}/swap-requests";
    private static final String ASSIGNMENT = "/api/v1/households/{h}/chores/{c}/assignment";
    private static final String COMPLETIONS = "/api/v1/households/{h}/chores/{c}/completions";
    private static final String CONFIRMATION = "/api/v1/households/{h}/chores/{c}/completions/{id}/confirmation";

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
        // Базовий порядок [Alice, Bob, Carol], відповідальний — Alice, цикл 1.
        join(aliceToken);
        join(bobToken);
        join(carolToken);
    }

    @Test
    @DisplayName("постійний обмін передає відповідальність одразу після прийняття")
    void permanentSwap_HandsOverResponsibility() throws Exception {
        assertThat(responsible()).isEqualTo(alice);

        String requestId = createRequest(aliceToken, bob, "PERMANENT", null);
        accept(requestId, bobToken).andExpect(status().isOk());

        assertThat(responsible()).isEqualTo(bob);
        // Базовий порядок змінився, але індекс лишився на місці відповідального.
        assertThat(db.text("select r.current_index::text from rotation_schedules r where r.chore_id = cast(? as uuid)",
                chore)).isEqualTo("0");
    }

    @Test
    @DisplayName("тимчасовий обмін діє лише у своєму циклі")
    void temporarySwap_WorksOnlyInItsCycle() throws Exception {
        // У циклі 2 базовий відповідальний — Bob, тому обмін Bob<->Alice має сенс.
        String requestId = createRequest(bobToken, alice, "TEMPORARY", 2);
        accept(requestId, aliceToken).andExpect(status().isOk());
        assertThat(responsible()).isEqualTo(alice);

        // Цикл 2: відповідальний — Alice завдяки тимчасовому обміну.
        aliceMarksAndBobConfirms();
        assertThat(db.text("select current_cycle_number::text from rotation_schedules where chore_id = cast(? as uuid)",
                chore)).isEqualTo("2");
        assertThat(responsible()).isEqualTo(alice);

        // Цикл 3: обмін циклу 2 більше не діє, відповідальний — Carol (базовий порядок).
        aliceMarksAndBobConfirms();
        assertThat(db.text("select current_cycle_number::text from rotation_schedules where chore_id = cast(? as uuid)",
                chore)).isEqualTo("3");
        assertThat(responsible()).isEqualTo(carol);
    }

    @Test
    @DisplayName("прийняття тимчасового обміну для поточного циклу → CYCLE_IN_PAST, запит лишається PENDING")
    void acceptingTemporaryForCurrentCycle_IsRejected() throws Exception {
        String requestId = createRequest(aliceToken, bob, "TEMPORARY", 2);
        // Ротація вже в циклі 2, тож обмін втратив сенс.
        jdbc.sql("update rotation_schedules set current_cycle_number = 2, current_index = 1 where chore_id = ?")
                .params(chore).update();

        accept(requestId, bobToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CYCLE_IN_PAST"));

        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'PENDING'", requestId))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("постійний обмін блокується непідтвердженим виконанням і приймається після відхилення")
    void permanentSwap_BlockedByPendingCompletion() throws Exception {
        String completionId = aliceMarks();
        String requestId = createRequest(aliceToken, bob, "PERMANENT", null);

        accept(requestId, bobToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SWAP_BLOCKED_BY_PENDING_COMPLETION"));
        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'PENDING'", requestId))
                .isEqualTo(1);

        call(post(CONFIRMATION, household, chore, completionId), bobToken, """
                {"approved":false}
                """).andExpect(status().isOk());

        accept(requestId, bobToken).andExpect(status().isOk());
        assertThat(responsible()).isEqualTo(bob);
    }

    @Test
    @DisplayName("запит тієї самої пари у зворотному напрямку відхиляється як дубль")
    void oppositeDirection_IsRejectedAsDuplicate() throws Exception {
        createRequest(aliceToken, bob, "PERMANENT", null);

        call(post(SWAPS, household, chore), bobToken, """
                {"receiverUserId":"%s","swapType":"PERMANENT"}
                """.formatted(alice))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SWAP_REQUEST_ALREADY_EXISTS"));

        assertThat(db.count("swap_requests", "chore_id = cast(? as uuid)", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("два тимчасові обміни тієї самої пари на один цикл: другий відхиляється при створенні")
    void secondTemporaryForSamePairAndCycle_IsRejected() throws Exception {
        createRequest(aliceToken, bob, "TEMPORARY", 2);

        call(post(SWAPS, household, chore), aliceToken, """
                {"receiverUserId":"%s","swapType":"TEMPORARY","cycleNumber":2}
                """.formatted(bob))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SWAP_REQUEST_ALREADY_EXISTS"));

        assertThat(db.count("swap_requests", "chore_id = cast(? as uuid) and cycle_number = 2", chore))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("два конфліктні тимчасові обміни одного циклу: друге прийняття відхиляється")
    void conflictingTemporaryAcceptance_IsRejected() throws Exception {
        // Базовий відповідальний циклу 2 — Bob, тому перший обмін Bob<->Alice, другий — Bob<->Carol.
        String first = createRequest(bobToken, alice, "TEMPORARY", 2);
        accept(first, aliceToken).andExpect(status().isOk());

        String second = createRequest(bobToken, carol, "TEMPORARY", 2);

        accept(second, carolToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SWAP_CONFLICTS_WITH_SCHEDULED_SWAP"));
        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'PENDING'", second))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("тимчасовий обмін, який нічого не змінить, відхиляється при створенні")
    void temporarySwapWithoutEffect_IsRejected() throws Exception {
        // У циклі 2 базовий відповідальний — Bob, тому обмін Alice<->Carol нічого не змінить.
        call(post(SWAPS, household, chore), aliceToken, """
                {"receiverUserId":"%s","swapType":"TEMPORARY","cycleNumber":2}
                """.formatted(carol))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SWAP_HAS_NO_EFFECT_IN_CYCLE"));

        assertThat(db.count("swap_requests")).isZero();
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private void join(String token) throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), token)
                .andExpect(status().isCreated());
    }

    private UUID responsible() throws Exception {
        String body = call(get(ASSIGNMENT, household, chore), aliceToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.currentResponsibleUserId"));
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

    private org.springframework.test.web.servlet.ResultActions accept(String requestId, String token) throws Exception {
        return call(patch(SWAPS + "/{id}", household, chore, requestId), token, """
                {"status":"ACCEPTED"}
                """);
    }

    private String aliceMarks() throws Exception {
        String body = call(post(COMPLETIONS, household, chore), aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private void aliceMarksAndBobConfirms() throws Exception {
        String completionId = aliceMarks();
        call(post(CONFIRMATION, household, chore, completionId), bobToken, """
                {"approved":true}
                """).andExpect(status().isOk());
    }

    private void bobMarksAndAliceConfirms() throws Exception {
        String body = call(post(COMPLETIONS, household, chore), bobToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completionId = JsonPath.read(body, "$.id");
        call(post(CONFIRMATION, household, chore, completionId), aliceToken, """
                {"approved":true}
                """).andExpect(status().isOk());
    }
}