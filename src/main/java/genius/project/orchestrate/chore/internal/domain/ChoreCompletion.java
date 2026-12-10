package genius.project.orchestrate.chore.internal.domain;

import genius.project.orchestrate.chore.ConfirmationStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Факт виконання обов'язку за цикл.
 * <p>{@code cycleNumber} — номер циклу ротації, у якому відмічено виконання; {@code null} означає
 * рядок, створений до появи цього поля (номер не відновлюється). Для одного циклу може існувати
 * щонайбільше одне не відхилене виконання.
 * <p>{@code version} — версія для оптимістичного блокування, прочитана з БД; {@code null} означає
 * новий запис. Зміна статусу підтвердження зберігає версію прочитаного об'єкта.
 */
public record ChoreCompletion(
    UUID id,
    UUID choreId,
    UUID completedByUserId,
    Instant completedAt,
    ConfirmationStatus status,
    UUID confirmedByUserId,
    Instant confirmedAt,
    Integer cycleNumber,
    Long version,
    String rejectionComment
) {
}
