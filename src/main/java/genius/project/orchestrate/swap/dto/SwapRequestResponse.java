package genius.project.orchestrate.swap.dto;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Запит на обмін чергою")
public record SwapRequestResponse(
        @Schema(description = "Ідентифікатор запиту", example = "e4b1d6a0-3c52-4f7e-8a19-6d2c9b0f5a73")
        UUID id,

        @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID choreId,

        @Schema(description = "Хто ініціював обмін")
        UserSummary initiator,

        @Schema(description = "Кому адресовано запит")
        UserSummary receiver,

        @Schema(description = "Статус запиту", example = "PENDING")
        SwapRequestStatus status,

        @Schema(description = "Тип обміну", example = "TEMPORARY")
        SwapType swapType,

        @Schema(description = "Цикл, на який діє тимчасовий обмін; null для PERMANENT",
                example = "3", nullable = true)
        Integer cycleNumber,

        @Schema(description = "Момент створення запиту в ISO-8601 UTC", example = "2026-10-05T18:45:00Z")
        Instant createdAt
) {}
