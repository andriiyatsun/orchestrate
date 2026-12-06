package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє статистику виконань за період: які статуси враховуються, межі періоду, розбивку за
 * обов'язками, наявність мешканців із нулем і відсутність колишніх мешканців.
 */
@IntegrationTest
@org.springframework.test.context.TestPropertySource(
        properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class ChoreStatisticsIntegrationTest extends IntegrationTestBase {

    private static final String STATISTICS = "/api/v1/households/{h}/statistics";

    private UUID alice;
    private UUID bob;
    private UUID household;
    private UUID choreOne;
    private UUID choreTwo;
    private String aliceToken;
    private String bobToken;

    private Instant from;
    private Instant to;

    @BeforeEach
    void setUp() throws Exception {
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        choreOne = db.chore(household, "Сміття", false);
        choreTwo = db.chore(household, "Пил", false);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
        from = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(1, ChronoUnit.DAYS);
        to = from.plus(30, ChronoUnit.DAYS);
    }

    @Test
    @DisplayName("враховуються CONFIRMED і NOT_REQUIRED, не враховуються PENDING і REJECTED")
    void countsOnlyFinalStatuses() throws Exception {
        completion(choreOne, alice, "CONFIRMED", from.plus(1, ChronoUnit.HOURS));
        completion(choreOne, alice, "NOT_REQUIRED", from.plus(2, ChronoUnit.HOURS));
        completion(choreOne, alice, "PENDING", from.plus(3, ChronoUnit.HOURS));
        completion(choreOne, alice, "REJECTED", from.plus(4, ChronoUnit.HOURS));

        call(statisticsRequest(), aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[?(@.user.id=='" + alice + "')].totalCount")
                        .value(org.hamcrest.Matchers.contains(2)));
    }

    @Test
    @DisplayName("from включно, to виключно")
    void periodBoundaries() throws Exception {
        completion(choreOne, alice, "CONFIRMED", from);
        completion(choreOne, alice, "CONFIRMED", to);

        call(statisticsRequest(), aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[?(@.user.id=='" + alice + "')].totalCount")
                        .value(org.hamcrest.Matchers.contains(1)));
    }

    @Test
    @DisplayName("виконання іншого дому не враховуються")
    void otherHouseholdIgnored() throws Exception {
        UUID otherHousehold = db.household(alice);
        UUID otherChore = db.chore(otherHousehold, "Інший", false);
        completion(otherChore, alice, "CONFIRMED", from.plus(1, ChronoUnit.HOURS));
        completion(choreOne, alice, "CONFIRMED", from.plus(1, ChronoUnit.HOURS));

        call(statisticsRequest(), aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members[?(@.user.id=='" + alice + "')].totalCount")
                        .value(org.hamcrest.Matchers.contains(1)));
    }

    @Test
    @DisplayName("мешканець без виконань присутній із нулем, колишній — відсутній")
    void residentsWithZeroAndFormerResident() throws Exception {
        UUID carol = db.user("carol@example.com");
        completion(choreOne, alice, "CONFIRMED", from.plus(1, ChronoUnit.HOURS));
        // Carol була мешканкою і вийшла: її виконання не мають з'являтися в статистиці.
        db.member(household, carol, MembershipPermission.CONFIRM_COMPLETIONS);
        completion(choreTwo, carol, "CONFIRMED", from.plus(2, ChronoUnit.HOURS));
        String carolToken = login("carol@example.com");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/households/{h}/members/{u}", household, carol), carolToken)
                .andExpect(status().isNoContent());

        String body = call(statisticsRequest(), aliceToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains(bob.toString());
        assertThat(body).doesNotContain(carol.toString());
        assertThat(body).containsPattern(
                "\"user\":\\{\"id\":\"" + bob + "\",\"displayName\":\"[^\"]*\"},\"totalCount\":0,\"byChore\":\\[]");
    }

    @Test
    @DisplayName("розбивка за обов'язками містить лише обов'язки з ненульовою кількістю")
    void breakdownByChore() throws Exception {
        completion(choreOne, alice, "CONFIRMED", from.plus(1, ChronoUnit.HOURS));
        completion(choreOne, alice, "CONFIRMED", from.plus(2, ChronoUnit.HOURS));
        completion(choreTwo, bob, "CONFIRMED", from.plus(3, ChronoUnit.HOURS));

        String body = call(statisticsRequest(), aliceToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("\"totalCount\":2");
        assertThat(body).contains("\"choreName\":\"Сміття\",\"count\":2");
        assertThat(body).contains("\"choreName\":\"Пил\",\"count\":1");
        // Bob має один обов'язок у розбивці, Alice — один.
        assertThat(body.split("\"choreId\"", -1).length - 1).isEqualTo(2);
    }

    @Test
    @DisplayName("from >= to дає 400")
    void invalidPeriod() throws Exception {
        call(get(STATISTICS, household).param("from", to.toString()).param("to", from.toString()), aliceToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

        call(get(STATISTICS, household).param("from", from.toString()).param("to", from.toString()), aliceToken)
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("не-мешканець отримує 403")
    void nonMemberForbidden() throws Exception {
        db.user("outsider@example.com");
        String outsiderToken = login("outsider@example.com");

        call(statisticsRequest(), outsiderToken).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("агрегатний запит виконується один раз на всю відповідь")
    void singleAggregateQuery() throws Exception {
        for (int index = 0; index < 5; index++) {
            UUID member = db.user("member" + index + "@example.com");
            db.member(household, member, MembershipPermission.CONFIRM_COMPLETIONS);
            completion(choreOne, member, "CONFIRMED", from.plus(index + 1, ChronoUnit.HOURS));
        }

        long before = queryCount();
        call(statisticsRequest(), aliceToken).andExpect(status().isOk());
        long statements = queryCount() - before;

        // Три запити: агрегат виконань, обов'язки дому, мешканці дому. Кількість мешканців не впливає.
        assertThat(statements).isLessThanOrEqualTo(4);
    }

    private void completion(UUID chore, UUID user, String status, Instant completedAt) {
        // Виконання без номера циклу: статистика не залежить від циклу, а унікальний індекс
        // (chore_id, cycle_number) не конфліктує, коли номер не заданий. Для фінальних статусів CHECK
        // вимагає заповнені confirmed_by_user_id і confirmed_at.
        boolean decided = "CONFIRMED".equals(status) || "REJECTED".equals(status);
        jdbc.sql("insert into chore_completions (id, chore_id, completed_by_user_id, completed_at, status, "
                        + "confirmed_by_user_id, confirmed_at, version) values (?, ?, ?, ?, ?, ?, ?, 0)")
                .params(UUID.randomUUID(), chore, user, java.sql.Timestamp.from(completedAt), status,
                        decided ? alice : null,
                        decided ? java.sql.Timestamp.from(completedAt) : null)
                .update();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder statisticsRequest() {
        return get(STATISTICS, household)
                .param("from", from.toString())
                .param("to", to.toString());
    }

    private long queryCount() {
        return entityManagerFactory.unwrap(org.hibernate.SessionFactory.class)
                .getStatistics().getPrepareStatementCount();
    }
}