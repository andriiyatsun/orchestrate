package genius.project.orchestrate.swap.internal.domain;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.swap.SwapRequestStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Запит на обмін чергою між двома учасниками ротації.
 * <p>{@code version} — версія для оптимістичного блокування, прочитана з БД; {@code null} означає
 * новий запит. Зміна статусу або умов обміну зберігає версію прочитаного об'єкта.
 */
public record SwapRequest(
        UUID id,
        UUID choreId,
        UUID initiatorUserId,
        UUID receiverUserId,
        SwapRequestStatus status,
        SwapType swapType,
        Integer cycleNumber,
        Instant createdAt,
        Long version
) {}
