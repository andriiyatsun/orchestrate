package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.TurnSwapRequestedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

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

    private final RotationService rotationService;

    TurnSwapRequestedEventListener(RotationService rotationService) {
        this.rotationService = rotationService;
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
