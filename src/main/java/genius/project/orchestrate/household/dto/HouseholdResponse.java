package genius.project.orchestrate.household.dto;

import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Домогосподарство")
public record HouseholdResponse(
        @Schema(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Назва домогосподарства", example = "Квартира на Хрещатику")
        String name,

        @Schema(description = "Власник — завжди рівно один користувач")
        UserSummary owner,

        @Schema(description = "Момент створення", example = "2026-10-05T10:15:30Z")
        Instant createdAt
) {
    public static HouseholdResponse from(Household household, Map<UUID, String> displayNames) {
        return new HouseholdResponse(household.id(), household.name(),
                UserSummary.of(household.ownerId(), displayNames), household.createdAt());
    }
}
