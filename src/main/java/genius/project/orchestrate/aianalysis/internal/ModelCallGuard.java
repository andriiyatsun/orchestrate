package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.common.exception.ServiceUnavailableException;
import jakarta.annotation.PreDestroy;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Component
class ModelCallGuard {

    static final String BUSY_CODE = "AI_ANALYSIS_BUSY";

    private final Semaphore permits;
    private final Duration totalTimeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    ModelCallGuard(@Value("${orchestrate.ai.max-concurrent-calls}") int maxConcurrentCalls,
                   @Value("${orchestrate.ai.total-timeout}") Duration totalTimeout) {
        this.permits = new Semaphore(maxConcurrentCalls);
        this.totalTimeout = totalTimeout;
    }

    <T> T call(Supplier<T> modelCall) {
        if (!permits.tryAcquire()) {
            throw new ServiceUnavailableException(BUSY_CODE,
                    "Too many photo analyses are running. Try again later.");
        }
        CompletableFuture<T> outcome = new CompletableFuture<>();
        Map<String, String> context = MDC.getCopyOfContextMap();
        executor.execute(() -> {
            if (context != null) {
                MDC.setContextMap(context);
            }
            try {
                T value = modelCall.get();
                permits.release();
                outcome.complete(value);
            } catch (Throwable ex) { // NOSONAR java:S1181 - the guard must observe Errors to release the slot and rethrow them unchanged
                permits.release();
                outcome.completeExceptionally(ex);
            }
        });
        return await(outcome);
    }

    private <T> T await(CompletableFuture<T> outcome) {
        try {
            return outcome.get(totalTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            throw new ModelCallTimeoutException(totalTimeout);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the model", ex);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            if (ex.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Model call failed", ex.getCause());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
