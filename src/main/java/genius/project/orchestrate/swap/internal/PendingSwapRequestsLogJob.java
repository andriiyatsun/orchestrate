package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;

import genius.project.orchestrate.swap.SwapRequestStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Локальна задача планувальника: пише в лог кількість запитів на обмін зі статусом PENDING.
 * Без ShedLock: задача лише читає дані й має виконуватися на кожному інстансі окремо.
 */
@Component
@ConditionalOnProperty(name = "orchestrate.scheduling.demo.enabled", havingValue = "true", matchIfMissing = true)
public class PendingSwapRequestsLogJob {

    private static final Logger log = LoggerFactory.getLogger(PendingSwapRequestsLogJob.class);

    private final SwapRequestRepository swapRequestRepository;

    public PendingSwapRequestsLogJob(SwapRequestRepository swapRequestRepository) {
        this.swapRequestRepository = swapRequestRepository;
    }

    @Scheduled(initialDelayString = "${orchestrate.scheduling.pending-swap-log.initial-delay:PT15S}",
            fixedDelayString = "${orchestrate.scheduling.pending-swap-log.interval:PT1M}")
    public void logPendingSwapRequests() {
        long pending = swapRequestRepository.countAllByStatus(SwapRequestStatus.PENDING);
        log.info("Pending swap requests: count={}", pending);
    }
}
