package genius.project.orchestrate.chore.internal.repository;

import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Порт збереження відкладених (тимчасових) обмінів.
 * <p>Записи живуть лише для свого циклу: {@link #deleteExpired} прибирає старіші за поточний цикл,
 * а {@link #deleteInvolving} — усі обміни, у яких бере участь користувач, який вийшов із дому.
 */
public interface ScheduledSwapRepository {

    ScheduledSwap save(ScheduledSwap swap);

    List<ScheduledSwap> findByChoreIdAndCycleNumber(UUID choreId, int cycleNumber);

    List<ScheduledSwap> findByChoreIds(Collection<UUID> choreIds);

    /** Видаляє записи обов'язку, де користувач є {@code from_user_id} або {@code to_user_id}. */
    void deleteInvolving(UUID choreId, UUID userId);

    void deleteExpired(UUID choreId, int currentCycleNumber);

    int deleteAllExpired();
}