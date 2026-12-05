package genius.project.orchestrate.integration;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.MemberRemovedFromHousehold;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Перевіряє, коли саме публікується подія про вихід учасника: після виходу чи видалення учасника —
 * так, після видалення всього дому — ні.
 */
@IntegrationTest
@Import(HouseholdEventPublicationIntegrationTest.RecorderConfig.class)
class HouseholdEventPublicationIntegrationTest extends IntegrationTestBase {

    /** Збирач подій: дає змогу побачити, чи подія справді опублікована в транзакції. */
    static class EventRecorder {

        private final List<MemberRemovedFromHousehold> events = new CopyOnWriteArrayList<>();

        @EventListener
        void on(MemberRemovedFromHousehold event) {
            events.add(event);
        }

        List<MemberRemovedFromHousehold> events() {
            return List.copyOf(events);
        }

        void clear() {
            events.clear();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RecorderConfig {

        @Bean
        EventRecorder eventRecorder() {
            return new EventRecorder();
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private EventRecorder recorder;

    private UUID alice;
    private UUID bob;
    private UUID household;
    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        recorder.clear();
        alice = db.user("alice@example.com");
        bob = db.user("bob@example.com");
        household = db.household(alice);
        db.member(household, bob, MembershipPermission.CONFIRM_COMPLETIONS);
        db.chore(household, "Сміття", false);
        aliceToken = login("alice@example.com");
        bobToken = login("bob@example.com");
    }

    @Test
    @DisplayName("вихід учасника публікує подію")
    void leaving_PublishesEvent() throws Exception {
        call(delete("/api/v1/households/{h}/members/{u}", household, bob), bobToken)
                .andExpect(status().isNoContent());

        assertThat(recorder.events())
                .containsExactly(new MemberRemovedFromHousehold(household, bob));
    }

    @Test
    @DisplayName("видалення всього дому не публікує подію")
    void deletingHousehold_DoesNotPublishEvent() throws Exception {
        call(delete("/api/v1/households/{id}", household), aliceToken)
                .andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isZero();
        assertThat(recorder.events()).isEmpty();
    }

    @Test
    @DisplayName("власник, який виходить наодинці, видаляє дім без події")
    void ownerLeavingAlone_DeletesHouseholdWithoutEvent() throws Exception {
        // Прибираємо другого учасника напряму, щоб власник лишився єдиним.
        jdbc.sql("delete from memberships where household_id = ? and user_id = ?")
                .params(household, bob).update();

        call(delete("/api/v1/households/{h}/members/{u}", household, alice), aliceToken)
                .andExpect(status().isNoContent());

        assertThat(db.count("households", "id = ?", household)).isZero();
        assertThat(recorder.events()).isEmpty();
    }
}