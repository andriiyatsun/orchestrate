package genius.project.orchestrate.chore.internal.repository;

import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Порт збереження обов'язків.
 * <p>{@link #findChoreIdsByHouseholdIdAndParticipant} повертає лише ідентифікатори: він потрібен,
 * коли учасника треба прибрати з усіх ротацій дому, і не має завантажувати колекції учасників
 * (інакше керована колекція з {@code orphanRemoval} поверне видалений рядок).
 */
public interface ChoreRepository {
    Chore save(Chore chore);

    Optional<Chore> findById(UUID choreId);

    List<Chore> findAll();
    List<ChoreWithParticipants> findAllWithParticipants(UUID householdId);
    Optional<ChoreWithParticipants> findByIdWithParticipants(UUID choreId);

    /** Усі обов'язки дому — для статистики потрібні їхні назви. */
    List<Chore> findAllByHouseholdId(UUID householdId);

    /** Ідентифікатори обов'язків дому, у яких користувач є учасником ротації. */
    List<UUID> findChoreIdsByHouseholdIdAndParticipant(UUID householdId, UUID userId);

    void deleteById(UUID choreId);
}