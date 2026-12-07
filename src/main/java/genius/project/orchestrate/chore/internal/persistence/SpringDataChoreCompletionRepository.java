package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ConfirmationStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data-репозиторій фактів виконання обов'язку.
 * <p>{@code existsByChoreIdAndCycleNumberAndStatusNot} реалізує перевірку «одне виконання на цикл»:
 * рядки зі статусом {@code REJECTED} не враховуються, бо після відхилення виконання можна
 * відмітити повторно. {@code existsByChoreIdAndCycleNumberAndStatus} виділяє ще не розглянуте
 * виконання {@code PENDING}, яке блокує постійний обмін у поточному циклі.
 */
@Repository
public interface SpringDataChoreCompletionRepository
        extends JpaRepository<ChoreCompletionEntity, UUID> {

    List<ChoreCompletionEntity> findByChoreId(UUID choreId);

    List<ChoreCompletionEntity> findByChoreIdInAndStatus(Collection<UUID> choreIds, ConfirmationStatus status);

    boolean existsByChoreIdAndCycleNumberAndStatusNot(
            UUID choreId, Integer cycleNumber, ConfirmationStatus status);

    boolean existsByChoreIdAndCycleNumberAndStatus(
            UUID choreId, Integer cycleNumber, ConfirmationStatus status);

    /**
     * Один агрегатний запит для статистики: кількість виконань у розрізі виконавця й обов'язку.
     * <p>Рядки виконань не завантажуються — повертається лише згрупований результат.
     */
    @Query("""
            SELECT c.completedByUserId AS userId, c.chore.id AS choreId, COUNT(c) AS total
            FROM ChoreCompletionEntity c
            WHERE c.chore.id IN (SELECT ch.id FROM ChoreEntity ch WHERE ch.householdId = :householdId)
              AND c.completedAt >= :from
              AND c.completedAt < :to
              AND c.status IN :statuses
            GROUP BY c.completedByUserId, c.chore.id
            """)
    List<CompletionCountRow> countByHouseholdAndPeriod(
            @Param("householdId") UUID householdId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("statuses") List<ConfirmationStatus> statuses);

    @Query("""
            SELECT c.chore.householdId AS householdId, c.completedByUserId AS userId, c.completedAt AS completedAt
            FROM ChoreCompletionEntity c
            WHERE c.status = :status AND c.completedAt < :cutoff
            """)
    List<OverdueRow> findOverdue(@Param("status") ConfirmationStatus status, @Param("cutoff") Instant cutoff);

    interface OverdueRow {

        UUID getHouseholdId();

        UUID getUserId();

        Instant getCompletedAt();
    }

    /** Проєкція рядка агрегату: виконавець, обов'язок і кількість. */
    interface CompletionCountRow {

        UUID getUserId();

        UUID getChoreId();

        long getTotal();
    }
}