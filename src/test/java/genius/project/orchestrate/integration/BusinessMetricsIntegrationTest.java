package genius.project.orchestrate.integration;

import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.IntegrationTestBase;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class BusinessMetricsIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    @DisplayName("Реєструються лічильники обмінів за статусом і результати задач планувальника")
    void businessAndSchedulerMetricsAreRegistered() {
        assertThat(meterRegistry.get("orchestrate.swap.requests").tag("status", "pending").gauge().value())
                .isZero();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(meterRegistry.find("tasks.scheduled.execution").timers()).isNotEmpty());
    }

    @Test
    @DisplayName("Група readiness доступна без автентифікації")
    void readinessIsPublic() throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
