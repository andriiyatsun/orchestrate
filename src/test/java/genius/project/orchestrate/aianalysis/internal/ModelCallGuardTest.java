package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.common.exception.ServiceUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelCallGuardTest {

    private ModelCallGuard guard;
    private final CountDownLatch release = new CountDownLatch(1);

    @AfterEach
    void tearDown() {
        release.countDown();
        guard.shutdown();
    }

    @Test
    @DisplayName("відповідь у межах ліміту повертається, а виняток прокидається без обгортки")
    void passesResultAndFailureThrough() {
        guard = new ModelCallGuard(1, Duration.ofSeconds(5));

        assertThat(guard.call(() -> "answer")).isEqualTo("answer");
        assertThatThrownBy(() -> guard.call(() -> {
            throw new IllegalArgumentException("boom");
        })).isInstanceOf(IllegalArgumentException.class).hasMessage("boom");
        assertThat(guard.call(() -> "again")).isEqualTo("again");
    }

    @Test
    @DisplayName("загальний ліміт часу обриває очікування")
    void stopsWaitingAfterTotalTimeout() {
        guard = new ModelCallGuard(1, Duration.ofMillis(200));

        assertThatThrownBy(() -> guard.call(this::hang)).isInstanceOf(ModelCallTimeoutException.class);
    }

    @Test
    @DisplayName("понад ліміт одночасних викликів повертається AI_ANALYSIS_BUSY")
    void rejectsCallsAboveConcurrencyLimit() throws Exception {
        guard = new ModelCallGuard(1, Duration.ofSeconds(5));
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> guard.call(() -> {
            started.countDown();
            return hang();
        }));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> guard.call(() -> "second"))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("errorCode").isEqualTo(ModelCallGuard.BUSY_CODE);

        release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("done");
        assertThat(guard.call(() -> "third")).isEqualTo("third");
    }

    private String hang() {
        try {
            release.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return "done";
    }
}
