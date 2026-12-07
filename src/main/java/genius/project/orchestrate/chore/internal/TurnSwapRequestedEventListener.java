package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.audit.AuditLogService;
import genius.project.orchestrate.audit.AuditRecord;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.TurnSwapRequestedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;

/**
 * Застосовує прийнятий обмін чергою до ротації.
 * <p>Слухач синхронний ({@link EventListener}): зміна порядку ротації є частиною прийняття обміну
 * і виконується в тій самій транзакції, що й зміна статусу запиту. Якщо {@code swap} падає,
 * транзакція відкочується і запит лишається {@code PENDING}. Сповіщення про обмін — окрема
 * побічна дія, тому {@code ChoreNotificationListener} лишається асинхронним
 * ({@code @ApplicationModuleListener}) і виконується після коміту.
 */
@Component
class TurnSwapRequestedEventListener {

    static final String APPLY_TURN_SWAP = "APPLY_TURN_SWAP";

    private final RotationService rotationService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    TurnSwapRequestedEventListener(RotationService rotationService, AuditLogService auditLogService, Clock clock) {
        this.rotationService = rotationService;
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    @TransactionalEventListener
    void recordApplied(TurnSwapRequestedEvent event) {
        auditLogService.record(AuditRecord.success(null, APPLY_TURN_SWAP, "TurnSwapRequestedEventListener.on",
                "actor=SYSTEM, choreId=%s, fromUserId=%s, toUserId=%s, swapType=%s, cycleNumber=%s".formatted(
                        event.choreId(), event.fromUserId(), event.toUserId(),
                        event.swapType(), event.cycleNumber()),
                null, clock.instant(), 0));
    }

    /**
     * Делегує зміну порядку ротації {@link RotationService#swap}. Виняток із {@code swap}
     * не перехоплюється: він відкочує транзакцію прийняття обміну.
     */
    @EventListener
    void on(TurnSwapRequestedEvent event) {
        rotationService.swap(
                event.choreId(),
                event.fromUserId(),
                event.toUserId(),
                event.swapType(),
                event.cycleNumber());
    }
}
