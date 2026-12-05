package genius.project.orchestrate.swap.internal.repository;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Порт збереження запитів на обмін чергою.
 * <p>{@link #existsPending} шукає дубль у будь-якому напрямку пари: запит A→B і B→A для того самого
 * обов'язку, того самого типу обміну і (для тимчасового) того самого циклу вважаються одним запитом.
 */
public interface SwapRequestRepository {

    SwapRequest save(SwapRequest swapRequest);

    Optional<SwapRequest> findById(UUID id);

    List<SwapRequest> findByChoreId(UUID choreId);

    List<SwapRequest> findByChoreIdAndStatus(UUID choreId, SwapRequestStatus status);

    /**
     * Чи є вже запит у стані {@code PENDING} для цієї пари учасників у будь-якому напрямку, цього
     * типу обміну і цього циклу ({@code null} для постійного обміну).
     */
    boolean existsPending(UUID choreId, UUID firstUserId, UUID secondUserId,
                          SwapType swapType, Integer cycleNumber);

    /** Усі запити в стані {@code PENDING}, де користувач є ініціатором або отримувачем. */
    List<SwapRequest> findPendingInvolving(UUID userId);

    SwapRequest update(SwapRequest swapRequest);

    void deleteById(UUID id);

    long countByStatus(UUID choreId, SwapRequestStatus status);

    /** Кількість запитів із цим статусом у всіх обов'язках. */
    long countAllByStatus(SwapRequestStatus status);

    Map<SwapRequestStatus, Long> countGroupedByStatus(UUID choreId);
}