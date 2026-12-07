package genius.project.orchestrate.chore.internal.repository;

import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Порт збереження фактів виконання обов'язку.
 * <p>{@link #existsActiveForCycle} відповідає на питання «чи вже є в цьому циклі виконання, яке
 * не відхилено» — саме на ньому тримається правило «одне виконання на цикл».
 * {@link #existsPendingForCycle} відрізняє ще не розглянуте виконання: воно блокує постійний обмін,
 * який змінив би відповідального поточного циклу.
 */
public interface ChoreCompletionRepository {

    /**
     * Кількість виконань, що враховуються в статистиці, у розрізі виконавця й обов'язку.
     * <p>Період: {@code from} включно, {@code to} виключно, за {@code completedAt}. Враховуються лише
     * статуси {@code CONFIRMED} і {@code NOT_REQUIRED}; обов'язки обмежені одним домом.
     */
    record CompletionCount(UUID userId, UUID choreId, long count) {
    }

    record OverdueCompletion(UUID householdId, UUID completedByUserId, Instant completedAt) {
    }

    List<OverdueCompletion> findPendingCompletedBefore(Instant cutoff);

    ChoreCompletion save(ChoreCompletion completion);

    Optional<ChoreCompletion> findById(UUID completionId);

    List<ChoreCompletion> findByChoreId(UUID choreId);

    List<ChoreCompletion> findPendingByChoreIds(Collection<UUID> choreIds);

    /** Чи існує для циклу виконання зі статусом, відмінним від {@code REJECTED}. */
    boolean existsActiveForCycle(UUID choreId, int cycleNumber);

    /** Чи існує для циклу виконання зі статусом {@code PENDING} (виконання без номера циклу не враховуються). */
    boolean existsPendingForCycle(UUID choreId, int cycleNumber);

    /**
     * Агрегує кількість виконань для статистики одним запитом ({@code COUNT} + {@code GROUP BY}),
     * не завантажуючи рядки виконань.
     */
    List<CompletionCount> countByHouseholdAndPeriod(UUID householdId, Instant from, Instant to);

    void deleteById(UUID completionId);
}