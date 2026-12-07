package genius.project.orchestrate.integration;

import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class ChoreHouseholdCacheIntegrationTest extends IntegrationTestBase {

    @Autowired
    private ChoreClient choreClient;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    @DisplayName("Приналежність обов'язку читається з кешу, а видалення обов'язку очищає його")
    void householdOfChore_IsCachedAndEvictedOnDelete() throws Exception {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);
        UUID chore = db.chore(household, "Посуд", false);
        double hits = cacheGets("hit");
        double misses = cacheGets("miss");

        assertThat(choreClient.householdIdOf(chore)).contains(household);
        assertThat(choreClient.householdIdOf(chore)).contains(household);

        assertThat(cacheGets("miss") - misses).isEqualTo(1);
        assertThat(cacheGets("hit") - hits).isEqualTo(1);

        call(delete("/api/v1/households/{h}/chores/{c}", household, chore), login("owner@example.com"))
                .andExpect(status().isNoContent());

        assertThat(choreClient.householdIdOf(chore)).isEmpty();
    }

    @Test
    @DisplayName("Відсутній обов'язок не кешується")
    void missingChore_IsNotCached() {
        UUID owner = db.user("owner@example.com");
        UUID household = db.household(owner);
        UUID chore = UUID.randomUUID();

        assertThat(choreClient.householdIdOf(chore)).isEmpty();
        jdbc.sql("insert into chores (id, household_id, name, recurrence_days, requires_confirmation, created_at) "
                        + "values (?, ?, 'Пізніший', 1, false, current_timestamp)")
                .params(chore, household).update();

        assertThat(choreClient.householdIdOf(chore)).contains(household);
    }

    private double cacheGets(String result) {
        return meterRegistry.get("cache.gets")
                .tags("cache", "chore-households", "result", result)
                .functionCounter()
                .count();
    }
}
