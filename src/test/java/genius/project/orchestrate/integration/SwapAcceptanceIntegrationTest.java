package genius.project.orchestrate.integration;

import com.jayway.jsonpath.JsonPath;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import genius.project.starter.notification.NotificationSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, що прийняття обміну чергою змінює порядок ротації синхронно, у тій самій транзакції,
 * і що збій зміни ротації відкочує прийняття. Сповіщення про обмін лишається асинхронною
 * побічною дією: воно не впливає на результат прийняття, але й не надсилається при відкаті.
 */
@IntegrationTest
class SwapAcceptanceIntegrationTest extends IntegrationTestBase {

    private static final String SWAP_URL = "/api/v1/households/{h}/chores/{c}/swap-requests";

    /** Тема сповіщення; константа слухача в модулі notification недоступна з інтеграційних тестів. */
    private static final String TURN_SWAP_REQUESTED_TOPIC = "chore.turn-swap-requested";

    @MockitoBean
    private NotificationSender notificationSender;

    private UUID alice;
    private UUID bob;
    private UUID household;
    private UUID chore;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        clearInvocations(notificationSender);
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        chore = db.chore(household, "Сміття", false);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
        // Порядок ротації [Alice, Bob], поточний відповідальний — Alice (position 0), цикл 1.
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), aliceToken)
                .andExpect(status().isCreated());
        call(post("/api/v1/households/{h}/chores/{c}/participants", household, chore), bobToken)
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("прийняття обміну: відповідь ACCEPTED, і порядок ротації вже змінений")
    void accept_ChangesRotationOrderBeforeResponding() throws Exception {
        String requestId = createPermanentRequest();

        call(patch(SWAP_URL + "/{id}", household, chore, requestId), bobToken, """
                {"status":"ACCEPTED"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Зміна порядку відбувається до відповіді API: перевіряємо стан БД одразу після виклику.
        // Індекс не змінюється, тому відповідальним стає отримувач.
        assertThat(db.count("rotation_order", "chore_id = ? and position = 0 and user_id = ?", chore, bob))
                .isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 1 and user_id = ?", chore, alice))
                .isEqualTo(1);
        assertThat(db.count("rotation_schedules", "chore_id = ? and current_index = 0", chore)).isEqualTo(1);
        assertThat(db.count("audit_log",
                "action = 'APPLY_TURN_SWAP' and user_id is null and arguments like 'actor=SYSTEM%'")).isEqualTo(1);
    }

    @Test
    @DisplayName("збій зміни ротації: запит лишається PENDING, порядок незмінний, сповіщення не надіслано")
    void swapFailure_KeepsRequestPendingAndSkipsNotification() throws Exception {
        // TEMPORARY на цикл 2, після чого ротація вже в циклі 2 → стратегія відхиляє обмін.
        String requestId = createTemporaryRequest(2);
        jdbc.sql("update rotation_schedules set current_cycle_number = 2 where chore_id = ?")
                .params(chore).update();

        call(patch(SWAP_URL + "/{id}", household, chore, requestId), bobToken, """
                {"status":"ACCEPTED"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CYCLE_IN_PAST"));

        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'PENDING'", requestId))
                .isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 0 and user_id = ?", chore, alice))
                .isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 1 and user_id = ?", chore, bob))
                .isEqualTo(1);
        // Подія не доходить до асинхронного слухача: транзакція відкотилась до коміту.
        verify(notificationSender, after(500).never()).send(any());
    }

    @Test
    @DisplayName("успішне прийняття надсилає сповіщення про обмін")
    void accept_SendsNotification() throws Exception {
        String requestId = createPermanentRequest();

        call(patch(SWAP_URL + "/{id}", household, chore, requestId), bobToken, """
                {"status":"ACCEPTED"}
                """).andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(notificationSender).send(argThat(notification ->
                        TURN_SWAP_REQUESTED_TOPIC.equals(notification.topic()))));
    }

    @Test
    @DisplayName("помилка надсилання сповіщення не скасовує прийняття обміну")
    void notificationFailure_DoesNotCancelAcceptance() throws Exception {
        doThrow(new IllegalStateException("notification channel is unavailable"))
                .when(notificationSender).send(any());
        String requestId = createPermanentRequest();

        call(patch(SWAP_URL + "/{id}", household, chore, requestId), bobToken, """
                {"status":"ACCEPTED"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        assertThat(db.count("swap_requests", "id = cast(? as uuid) and status = 'ACCEPTED'", requestId))
                .isEqualTo(1);
        assertThat(db.count("rotation_order", "chore_id = ? and position = 0 and user_id = ?", chore, bob))
                .isEqualTo(1);
        // Слухач справді намагався надіслати сповіщення — і його помилка нічого не відкотила.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(notificationSender).send(any()));
    }

    private String createPermanentRequest() throws Exception {
        String body = call(post(SWAP_URL, household, chore), aliceToken, """
                {"receiverUserId":"%s","swapType":"PERMANENT"}
                """.formatted(bob))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String createTemporaryRequest(int cycleNumber) throws Exception {
        String body = call(post(SWAP_URL, household, chore), aliceToken, """
                {"receiverUserId":"%s","swapType":"TEMPORARY","cycleNumber":%d}
                """.formatted(bob, cycleNumber))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
