package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.internal.persistence.ChoreCompletionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data-репозиторій фактів виконання обов'язку.
 * <p>{@code existsByChoreIdAndCycleNumberAndStatusNot} реалізує перевірку «одне виконання на цикл»:
 * рядки зі статусом {@code REJECTED} не враховуються, бо після відхилення виконання можна
 * відмітити повторно.
 */
@Repository
public interface SpringDataChoreCompletionRepository
        extends JpaRepository<ChoreCompletionEntity, UUID> {

    List<ChoreCompletionEntity> findByChoreId(UUID choreId);

    boolean existsByChoreIdAndCycleNumberAndStatusNot(
            UUID choreId, Integer cycleNumber, ConfirmationStatus status);
}