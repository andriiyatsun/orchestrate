package genius.project.orchestrate.chore.dto;

import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.user.UserSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Поточний відповідальний за обов'язок на активний цикл")
public record AssignmentResponse(
        @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID choreId,
        @Schema(description = "Відповідальний на поточний цикл з урахуванням тимчасових обмінів; "
                + "null, якщо група виконання порожня", nullable = true)
        UserSummary currentResponsible,
        @Schema(description = "Номер поточного циклу", example = "1")
        int cycleNumber,
        @Schema(description = "Момент початку поточного циклу; null, якщо ротація ще не починалась",
                example = "2026-10-05T10:26:00Z", nullable = true)
        Instant cycleStartedAt,
        @Schema(description = "Дедлайн циклу: початок циклу + періодичність обов'язку; null, якщо даних немає",
                example = "2026-10-12T10:26:00Z", nullable = true)
        Instant dueAt,
        @Schema(description = "Чи дедлайн уже минув на момент відповіді", example = "false")
        boolean overdue
) {

    public static AssignmentResponse unassigned(UUID choreId) {
        return new AssignmentResponse(choreId, null, 0, null, null, false);
    }

    public static AssignmentResponse from(RotationSchedule schedule,
                                          UserSummary currentResponsible,
                                          Instant dueAt,
                                          boolean overdue) {
        return new AssignmentResponse(
                schedule.choreId(),
                currentResponsible,
                schedule.currentCycleNumber(),
                schedule.cycleStartedAt(),
                dueAt,
                overdue);
    }
}
