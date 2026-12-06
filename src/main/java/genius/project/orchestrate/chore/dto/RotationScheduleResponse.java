package genius.project.orchestrate.chore.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Розклад ротації відповідальних за обов'язок")
public record RotationScheduleResponse(
        @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID choreId,
        @Schema(description = "Базовий порядок учасників у ротації")
        List<UserSummary> order,
        @Schema(description = "Відповідальний на поточний цикл з урахуванням тимчасових обмінів; "
                + "null, якщо група порожня", nullable = true)
        UserSummary currentResponsible,
        @Schema(description = "Номер поточного циклу", example = "1")
        int cycleNumber,
        @Schema(description = "Момент початку поточного циклу", example = "2026-10-05T10:26:00Z")
        Instant cycleStartedAt
) {

    public static RotationScheduleResponse from(RotationSchedule schedule,
                                                UUID currentResponsibleUserId,
                                                Map<UUID, String> displayNames) {
        return new RotationScheduleResponse(
                schedule.choreId(),
                schedule.baseOrder().stream()
                        .map(userId -> UserSummary.of(userId, displayNames))
                        .toList(),
                UserSummary.of(currentResponsibleUserId, displayNames),
                schedule.currentCycleNumber(),
                schedule.cycleStartedAt());
    }

    @JsonIgnore
    public UUID currentResponsibleId() {
        return currentResponsible == null ? null : currentResponsible.id();
    }
}
