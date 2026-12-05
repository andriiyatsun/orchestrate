package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що доменні винятки модулів {@code chore} і {@code swap} віддають ті самі HTTP-статуси
 * й коди, що й до виділення їх в окремі класи.
 */
@IntegrationTest
class DomainExceptionMappingIntegrationTest extends IntegrationTestBase {

    private UUID alice;
    private UUID bob;
    private UUID household;
    private UUID chore;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        chore = db.chore(household, "Сміття", true);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
    }

    @Test
    @DisplayName("NO_ACTIVE_ASSIGNMENT: 409, коли в обов'язку немає учасників")
    void noActiveAssignment() throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/completions", household, chore), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_ACTIVE_ASSIGNMENT"));
    }

    @Test
    @DisplayName("ALREADY_PARTICIPANT: 409 при повторному приєднанні")
    void alreadyParticipant() throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PARTICIPANT"));
    }

    @Test
    @DisplayName("COMPLETION_ALREADY_EXISTS_FOR_CYCLE: 409 на друге виконання в циклі")
    void completionAlreadyExists() throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/completions", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/completions", household, chore), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLETION_ALREADY_EXISTS_FOR_CYCLE"));
    }

    @Test
    @DisplayName("SWAP_REQUEST_NOT_FOUND: 404 для неіснуючого запиту на обмін")
    void swapRequestNotFound() throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(get("/api/v1/households/{h}/chores/{c}/swap-requests/{id}", household, chore, UUID.randomUUID()), aliceToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SWAP_REQUEST_NOT_FOUND"));
    }

    @Test
    @DisplayName("COMPLETION_NOT_DELETABLE: 409 для підтвердженого виконання")
    void completionNotDeletable() throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        String body = call(post("/api/v1/households/{h}/chores/{c}/completions", household, chore), aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completionId = com.jayway.jsonpath.JsonPath.read(body, "$.id");
        call(post("/api/v1/households/{h}/chores/{c}/completions/{id}/confirmation", household, chore, completionId), bobToken, """
                {"approved":true}
                """).andExpect(status().isOk());

        call(delete("/api/v1/households/{h}/chores/{c}/completions/{id}", household, chore, completionId), aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLETION_NOT_DELETABLE"));
    }
}