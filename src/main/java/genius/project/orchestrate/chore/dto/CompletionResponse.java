package genius.project.orchestrate.chore.dto;

import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Запис про виконання обов'язку")
public record CompletionResponse(
        @Schema(description = "Ідентифікатор запису", example = "c0a8f3d2-6b1e-4f9a-9d3c-5e7b8a1f2c4d")
        UUID id,
        @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID choreId,
        @Schema(description = "Хто відмітив виконання")
        UserSummary completedBy,
        @Schema(description = "Момент відмітки виконання", example = "2026-10-05T18:00:00Z")
        Instant completedAt,
        @Schema(description = "Статус підтвердження", example = "PENDING")
        ConfirmationStatus status,
        @Schema(description = "Хто підтвердив або відхилив; null, доки рішення немає", nullable = true)
        UserSummary confirmedBy,
        @Schema(description = "Момент рішення; null, доки рішення немає",
                example = "2026-10-05T18:30:00Z", nullable = true)
        Instant confirmedAt,
        @Schema(description = "Коментар перевіряючого до відхиленого виконання", nullable = true,
                example = "Під раковиною лишився брудний посуд")
        String rejectionComment
) {

    public static CompletionResponse from(ChoreCompletion completion, Map<UUID, String> displayNames) {
        return new CompletionResponse(
                completion.id(),
                completion.choreId(),
                UserSummary.of(completion.completedByUserId(), displayNames),
                completion.completedAt(),
                completion.status(),
                UserSummary.of(completion.confirmedByUserId(), displayNames),
                completion.confirmedAt(),
                completion.rejectionComment());
    }
}
