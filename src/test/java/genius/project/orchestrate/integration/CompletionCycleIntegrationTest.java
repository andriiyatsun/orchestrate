package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє правило «одне виконання на цикл ротації»: повторна відмітка в тому самому циклі
 * відхиляється, після {@code REJECTED} відмітити можна знову, у новому циклі — теж, а підтвердження
 * виконання зі старішого циклу не просуває ротацію.
 */
@IntegrationTest
class CompletionCycleIntegrationTest extends IntegrationTestBase {

    private static final String COMPLETIONS = "/api/v1/households/{h}/chores/{c}/completions";
    private static final String CONFIRMATION = "/api/v1/households/{h}/chores/{c}/completions/{id}/confirmation";

    @Autowired
    private RotationService rotationService;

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
        // Порядок [Alice, Bob], відповідальний — Alice, цикл 1.
        join(aliceToken);
        join(bobToken);
    }

    @Test
    @DisplayName("повторна відмітка в тому самому циклі → 409 COMPLETION_ALREADY_EXISTS_FOR_CYCLE")
    void secondCompletionInSameCycle_IsRejected() throws Exception {
        markCompleted(aliceToken).andExpect(status().isCreated());

        markCompleted(aliceToken)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLETION_ALREADY_EXISTS_FOR_CYCLE"));

        assertThat(db.count("chore_completions", "chore_id = ?", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("після REJECTED відмітити виконання в тому самому циклі можна знову")
    void markingAgainAfterRejection_Succeeds() throws Exception {
        String first = markCompleted(aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.id");

        call(post(CONFIRMATION, household, chore, firstId), bobToken, """
                {"approved":false}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        markCompleted(aliceToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(db.count("chore_completions", "chore_id = ? and status = 'REJECTED'", chore)).isEqualTo(1);
        assertThat(db.count("chore_completions", "chore_id = ? and status = 'PENDING'", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("після advance відмітка в новому циклі успішна і має новий cycle_number")
    void markingInNewCycle_Succeeds() throws Exception {
        String body = markCompleted(aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completionId = JsonPath.read(body, "$.id");

        call(post(CONFIRMATION, household, chore, completionId), bobToken, """
                {"approved":true}
                """).andExpect(status().isOk());

        markCompleted(bobToken).andExpect(status().isCreated());

        assertThat(db.count("chore_completions",
                "chore_id = ? and cycle_number = 1 and status = 'CONFIRMED'", chore)).isEqualTo(1);
        assertThat(db.count("chore_completions",
                "chore_id = ? and cycle_number = 2 and status = 'PENDING'", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("дві одночасні відмітки одного циклу: один рядок у БД, другий запит → 409")
    void twoConcurrentMarks_LeaveSingleRow() throws Exception {
        List<Integer> statuses = runConcurrently(
                () -> markCompletedStatus(aliceToken),
                () -> markCompletedStatus(aliceToken));

        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status != 201).allSatisfy(status ->
                assertThat(status).isEqualTo(409));
        assertThat(db.count("chore_completions", "chore_id = ?", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("підтвердження виконання зі старішого циклу не просуває ротацію")
    void confirmingStaleCycle_DoesNotAdvanceRotation() throws Exception {
        String body = markCompleted(aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completionId = JsonPath.read(body, "$.id");

        // Ротація перейшла в цикл 2 іншим шляхом, виконання лишилось у циклі 1.
        rotationService.advance(chore);

        call(post(CONFIRMATION, household, chore, completionId), bobToken, """
                {"approved":true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(db.count("rotation_schedules",
                "chore_id = ? and current_index = 1 and current_cycle_number = 2", chore)).isEqualTo(1);
    }

    @Test
    @DisplayName("кілька старих рядків із cycle_number = NULL не порушують унікальний індекс")
    void legacyNullCycleRows_DoNotViolateIndex() {
        for (int i = 0; i < 3; i++) {
            jdbc.sql("insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status) "
                            + "values (?, ?, ?, current_timestamp, 'PENDING')")
                    .params(UUID.randomUUID(), chore, alice)
                    .update();
        }

        assertThat(db.count("chore_completions", "chore_id = ? and cycle_number is null", chore))
                .isEqualTo(3);
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private void join(String token) throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), token)
                .andExpect(status().isCreated());
    }

    private ResultActions markCompleted(String token) throws Exception {
        return call(post(COMPLETIONS, household, chore), token);
    }

    private int markCompletedStatus(String token) throws Exception {
        return mvc.perform(post(COMPLETIONS, household, chore)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getStatus();
    }

    /** Запускає дві дії одночасно (спільний бар'єр) і повертає їхні HTTP-статуси. */
    @SafeVarargs
    private List<Integer> runConcurrently(Callable<Integer>... actions) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(actions.length);
        ExecutorService pool = Executors.newFixedThreadPool(actions.length);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> action : actions) {
                Callable<Integer> synchronizedAction = () -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return action.call();
                };
                futures.add(pool.submit(synchronizedAction));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }
}
