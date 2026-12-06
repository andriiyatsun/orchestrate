package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що одночасні запити на ту саму зміну не застосовують її двічі.
 * <p>Потоки синхронізуються {@link CyclicBarrier} без «сонних» пауз: обидва запити стартують
 * одночасно, а результат визначає оптимістичне блокування. Другий запит відхиляється або
 * конфліктом версій або вже зміненим статусом (обидва — 409) — в обох випадках зміна відбулась один раз.
 */
@IntegrationTest
class ConcurrentModificationIntegrationTest extends IntegrationTestBase {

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
        join(aliceToken);
        join(bobToken);
        join(carolToken);
    }

    @Test
    @DisplayName("два одночасні прийняття одного обміну: одне успішне, порядок змінено один раз")
    void twoConcurrentAcceptances_ApplySwapOnce() throws Exception {
        String requestId = createPermanentRequest();
        String url = "/api/v1/households/%s/chores/%s/swap-requests/%s".formatted(household, chore, requestId);

        List<Integer> statuses = runConcurrently(
                () -> patchSwapStatus(url, bobToken, "ACCEPTED"),
                () -> patchSwapStatus(url, bobToken, "ACCEPTED"));

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(1);
        assertThat(statuses).filteredOn(status -> status != 200)
                .allSatisfy(status -> assertThat(status).isEqualTo(409));
        // Обмін застосовано рівно один раз: порядок [Bob, Alice, Carol], індекс лишився 0, тож
        assertThat(db.count("rotation_order", "chore_id = ? and position = 0 and user_id = ?", chore, bob))
                .isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 1 and user_id = ?", chore, alice))
                .isEqualTo(1);
        assertThat(db.count("rotation_schedules", "chore_id = ? and current_index = 0", chore)).isEqualTo(1);
        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'ACCEPTED'", requestId))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("два одночасні підтвердження одного виконання: ротація просувається один раз")
    void twoConcurrentConfirmations_AdvanceRotationOnce() throws Exception {
        String body = call(post("/api/v1/households/{h}/chores/{id}/completions", household, chore), aliceToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String completionId = JsonPath.read(body, "$.id");
        String url = "/api/v1/households/%s/chores/%s/completions/%s/confirmation".formatted(household, chore, completionId);

        List<Integer> statuses = runConcurrently(
                () -> confirm(url, bobToken),
                () -> confirm(url, carolToken));

        assertThat(statuses).filteredOn(status -> status == 200).hasSize(1);
        assertThat(statuses).filteredOn(status -> status != 200)
                .allSatisfy(status -> assertThat(status).isEqualTo(409));
        // Ротація просунулась рівно на один цикл: [Alice, Bob, Carol] → відповідальний Bob, цикл 2.
        assertThat(db.count("rotation_schedules",
                "chore_id = ? and current_index = 1 and current_cycle_number = 2", chore)).isEqualTo(1);
        assertThat(db.count("chore_completions",
                "id = cast(? as uuid) and status = 'CONFIRMED'", completionId)).isEqualTo(1);
        assertThat(db.count("chore_completions")).isEqualTo(1);
    }

    // -------------------------------------------------------------------------
    // допоміжні методи
    // -------------------------------------------------------------------------

    private void join(String token) throws Exception {
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), token)
                .andExpect(status().isCreated());
    }

    private String createPermanentRequest() throws Exception {
        String body = call(post("/api/v1/households/{h}/chores/{c}/swap-requests", household, chore), aliceToken, """
                {"receiverUserId":"%s","swapType":"PERMANENT"}
                """.formatted(bob))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private int patchSwapStatus(String url, String token, String status) throws Exception {
        return mvc.perform(patch(url)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"%s\"}".formatted(status)))
                .andReturn().getResponse().getStatus();
    }

    private int confirm(String url, String token) throws Exception {
        return mvc.perform(post(url)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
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
