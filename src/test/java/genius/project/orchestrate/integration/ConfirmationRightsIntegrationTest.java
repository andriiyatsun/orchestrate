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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє права того, хто підтверджує виконання: лише учасник дому з правом
 * {@code CONFIRM_COMPLETIONS} (власник має всі права). Учасником групи виконання обов'язку бути
 * не обов'язково, а сам виконавець підтвердити себе не може.
 */
@IntegrationTest
class ConfirmationRightsIntegrationTest extends IntegrationTestBase {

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
        // Carol — учасниця дому без права підтверджувати.
        db.member(household, carol);
        chore = db.chore(household, "Сміття", true);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
        carolToken = login("carol@example.com");
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), bobToken)
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("власник підтверджує виконання іншого учасника, навіть не входячи до групи обов'язку")
    void ownerConfirmsAnotherUsersCompletion() throws Exception {
        String completionId = bobMarks();

        call(post(CONFIRMATION, household, chore, completionId), aliceToken, """
                {"approved":true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedByUserId").value(alice.toString()));
    }

    @Test
    @DisplayName("учасниця дому без права CONFIRM_COMPLETIONS не може підтвердити")
    void memberWithoutPermission_CannotConfirm() throws Exception {
        String completionId = aliceMarks();

        call(post(CONFIRMATION, household, chore, completionId), carolToken, """
                {"approved":true}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFIRMER_LACKS_PERMISSION"));

        assertThat(db.text("select status from chore_completions where id = cast(? as uuid)", completionId))
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("користувач поза домом не може підтвердити")
    void nonMember_CannotConfirm() throws Exception {
        UUID outsider = db.user("outsider@example.com");
        String outsiderToken = login("outsider@example.com");
        String completionId = aliceMarks();

        call(post(CONFIRMATION, household, chore, completionId), outsiderToken, """
                {"approved":false}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFIRMER_NOT_HOUSEHOLD_MEMBER"));

        assertThat(db.text("select status from chore_completions where id = cast(? as uuid)", completionId))
                .isEqualTo("PENDING");
        assertThat(outsider).isNotNull();
    }

    @Test
    @DisplayName("виконавець не може підтвердити власне виконання")
    void performer_CannotConfirmOwnCompletion() throws Exception {
        String completionId = aliceMarks();

        call(post(CONFIRMATION, household, chore, completionId), aliceToken, """
                {"approved":true}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_CONFIRMATION_NOT_ALLOWED"));
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private String aliceMarks() throws Exception {
        String body = call(post(COMPLETIONS, household, chore), aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String bobMarks() throws Exception {
        // Відповідальна за цикл — Alice, тому спершу вона відмічає, а далі Bob підтверджує.
        // Для сценарію з Bob як виконавцем його призначає адміністратор і ротація переходить до нього.
        String aliceCompletion = aliceMarks();
        call(post(CONFIRMATION, household, chore, aliceCompletion), bobToken, """
                {"approved":true}
                """).andExpect(status().isOk());

        String body = call(post(COMPLETIONS, household, chore), bobToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}