package genius.project.orchestrate.chore.client;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Публічний API модуля {@code chore} для інших модулів.
 * <p>Методи про відповідального й виконання враховують тимчасові обміни поточного циклу, тому
 * інші модулі бачать той самий стан ротації, що й сервіси модуля.
 */
public interface ChoreClient {

    boolean isParticipant(UUID choreId, UUID userId);

    int currentCycleNumber(UUID choreId);

    /** Відповідальний на поточний цикл з урахуванням тимчасових обмінів. */
    Optional<UUID> currentResponsible(UUID choreId);

    /** Відповідальний за базовим порядком у вказаному циклі, без урахування тимчасових обмінів. */
    UUID baseResponsibleAtCycle(UUID choreId, int cycleNumber);

    /** Чи має поточний цикл виконання зі статусом {@code PENDING}. */
    boolean hasPendingCompletionInCurrentCycle(UUID choreId);

    /** Чи є в циклі відкладений обмін, у якому бере участь хтось із переданих користувачів. */
    boolean hasScheduledSwapInvolving(UUID choreId, int cycleNumber, Set<UUID> userIds);

    /** Дім, якому належить обов'язок; порожній {@code Optional}, якщо обов'язку немає. */
    Optional<UUID> householdIdOf(UUID choreId);

    String nameOf(UUID choreId);

    List<UUID> participantIdsOf(UUID choreId);
}