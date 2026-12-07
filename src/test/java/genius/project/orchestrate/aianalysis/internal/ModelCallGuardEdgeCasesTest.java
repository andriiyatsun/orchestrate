package genius.project.orchestrate.aianalysis.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelCallGuardEdgeCasesTest {

    private ModelCallGuard guard;

    @BeforeEach
    void setUp() {
        guard = new ModelCallGuard(2, Duration.ofSeconds(5));
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        guard.shutdown();
    }

    @Test
    @DisplayName("MDC context of the caller is visible inside the model call")
    void propagatesMdcContext() {
        MDC.put("requestId", "req-1");

        String seen = guard.call(() -> MDC.get("requestId"));

        assertThat(seen).isEqualTo("req-1");
    }

    @Test
    @DisplayName("an Error from the model call is rethrown as is")
    void rethrowsErrorUnchanged() {
        AssertionError error = new AssertionError("fatal");

        assertThatThrownBy(() -> guard.call(() -> {
            throw error;
        })).isSameAs(error);
    }

    @Test
    @DisplayName("a checked exception from the model call is wrapped in IllegalStateException")
    void wrapsCheckedException() {
        Exception checked = new Exception("checked");

        assertThatThrownBy(() -> guard.call(() -> sneakyThrow(checked)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Model call failed")
                .hasCause(checked);
    }

    @Test
    @DisplayName("interrupting the waiting caller restores the interrupt flag and fails the call")
    void restoresInterruptFlag() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicBoolean interruptFlag = new AtomicBoolean();

        Thread caller = new Thread(() -> {
            try {
                guard.call(() -> {
                    started.countDown();
                    awaitQuietly(release);
                    return "late";
                });
            } catch (Throwable ex) {
                failure.set(ex);
                interruptFlag.set(Thread.currentThread().isInterrupted());
            }
        });
        caller.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        caller.interrupt();
        caller.join(5000);
        release.countDown();

        assertThat(failure.get())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Interrupted");
        assertThat(interruptFlag.get()).isTrue();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> String sneakyThrow(Throwable throwable) throws E {
        throw (E) throwable;
    }
}
