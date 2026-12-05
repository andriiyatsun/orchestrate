package genius.project.orchestrate.household.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Відповідь на створення домогосподарства: сам дім і одразу згенерований код запрошення.
 * <p>Окремий DTO, щоб код не з'являвся в решті відповідей про дім.
 */
@Schema(description = "Створене домогосподарство разом із кодом запрошення")
public record HouseholdCreatedResponse(
        @Schema(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Назва домогосподарства", example = "Квартира на Хрещатику")
        String name,

        @Schema(description = "Ідентифікатор власника", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID ownerId,

        @Schema(description = "Момент створення", example = "2026-10-05T10:15:30Z")
        Instant createdAt,

        @Schema(description = "Код запрошення, яким можна приєднатися до дому", example = "AB12CD34")
        String inviteCode,

        @Schema(description = "Кінець строку дії коду", example = "2026-10-12T10:15:30Z")
        Instant inviteCodeExpiresAt
) {
}
