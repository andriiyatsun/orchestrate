package genius.project.orchestrate.chore.internal.repository;

import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Порт збереження фактів виконання обов'язку.
 * <p>{@link #existsActiveForCycle} відповідає на питання «чи вже є в цьому циклі виконання, яке
 * не відхилено» — саме на ньому тримається правило «одне виконання на цикл».
 */
public interface ChoreCompletionRepository {

    ChoreCompletion save(ChoreCompletion completion);

    Optional<ChoreCompletion> findById(UUID completionId);

    List<ChoreCompletion> findByChoreId(UUID choreId);

    /** Чи існує для циклу виконання зі статусом, відмінним від {@code REJECTED}. */
    boolean existsActiveForCycle(UUID choreId, int cycleNumber);

    void deleteById(UUID completionId);
}
