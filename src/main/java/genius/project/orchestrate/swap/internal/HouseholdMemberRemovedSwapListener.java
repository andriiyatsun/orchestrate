package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.household.MemberRemovedFromHousehold;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Відхиляє незавершені запити на обмін колишнього учасника дому.
 * <p>Слухач синхронний ({@link EventListener}) і працює в транзакції видалення членства, тому
 * помилка відкочує і видалення. Запит переводиться в {@code REJECTED} наявним автоматом станів;
 * повідомлення про обмін не публікується, бо обмін не відбувся.
 */
@Component
class HouseholdMemberRemovedSwapListener {

    private static final Logger log = LoggerFactory.getLogger(HouseholdMemberRemovedSwapListener.class);

    private final SwapRequestRepository repository;
    private final ChoreClient choreClient;

    HouseholdMemberRemovedSwapListener(SwapRequestRepository repository, ChoreClient choreClient) {
        this.repository = repository;
        this.choreClient = choreClient;
    }

    @EventListener
    void on(MemberRemovedFromHousehold event) {
        for (SwapRequest request : repository.findPendingInvolving(event.userId())) {
            boolean sameHousehold = choreClient.householdIdOf(request.choreId())
                    .filter(householdId -> householdId.equals(event.householdId()))
                    .isPresent();
            if (!sameHousehold) {
                continue;
            }
            if (!request.status().canTransitionTo(SwapRequestStatus.REJECTED)) {
                throw new IllegalStateException(
                        "Swap request '%s' cannot move from %s to REJECTED."
                                .formatted(request.id(), request.status()));
            }
            repository.update(new SwapRequest(
                    request.id(),
                    request.choreId(),
                    request.initiatorUserId(),
                    request.receiverUserId(),
                    SwapRequestStatus.REJECTED,
                    request.swapType(),
                    request.cycleNumber(),
                    request.createdAt(),
                    request.version()));
            log.info("Swap request rejected after a member left: requestId={}, userId={}",
                    request.id(), event.userId());
        }
    }
}