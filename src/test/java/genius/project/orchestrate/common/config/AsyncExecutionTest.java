package genius.project.orchestrate.common.config;

import genius.project.orchestrate.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AsyncExecutionTest {

    @Autowired
    private ThreadPoolTaskExecutor applicationTaskExecutor;

    @Autowired
    private ThreadPoolTaskScheduler taskScheduler;

    @AfterEach
    void clearContext() {
        MDC.clear();
    }

    @Test
    @DisplayName("пул асинхронних слухачів обмежений і має власний префікс потоків")
    void executorIsBounded() {
        assertThat(applicationTaskExecutor.getThreadNamePrefix()).isEqualTo("orchestrate-async-");
        assertThat(applicationTaskExecutor.getCorePoolSize()).isEqualTo(4);
        assertThat(applicationTaskExecutor.getMaxPoolSize()).isEqualTo(8);
        assertThat(applicationTaskExecutor.getQueueCapacity()).isEqualTo(200);
    }

    @Test
    @DisplayName("traceId потоку запиту переходить в асинхронний потік")
    void traceIdIsCopiedToAsyncThread() throws Exception {
        MDC.put("traceId", "request-42");

        String seen = CompletableFuture.supplyAsync(() -> MDC.get("traceId"), applicationTaskExecutor)
                .get(5, TimeUnit.SECONDS);

        assertThat(seen).isEqualTo("request-42");
    }

    @Test
    @DisplayName("кожен запуск задачі планувальника отримує власний traceId")
    void everyScheduledRunGetsItsOwnTraceId() throws Exception {
        List<String> seen = new ArrayList<>();

        for (int run = 0; run < 2; run++) {
            CompletableFuture<String> traceId = new CompletableFuture<>();
            taskScheduler.schedule(() -> traceId.complete(MDC.get("traceId")), Instant.now());
            seen.add(traceId.get(5, TimeUnit.SECONDS));
        }

        assertThat(seen).doesNotContainNull().doesNotHaveDuplicates();
    }
}
