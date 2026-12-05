package genius.project.orchestrate.chore.dto;

import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Поточний відповідальний за обов'язок на активний цикл")
public record AssignmentResponse(
        @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID choreId,

        @Schema(description = "Відповідальний на поточний цикл з урахуванням тимчасових обмінів",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID currentResponsibleUserId,

        @Schema(description = "Номер поточного циклу", example = "1")
        int cycleNumber,

        @Schema(description = "Момент початку поточного циклу", example = "2026-10-05T10:26:00Z")
        Instant cycleStartedAt,

        @Schema(description = "Дедлайн циклу: початок циклу + періодичність обов'язку; null, якщо даних немає",
                example = "2026-10-12T10:26:00Z")
        Instant dueAt,

        @Schema(description = "Чи дедлайн уже минув на момент відповіді", example = "false")
        boolean overdue
) {
    /** Призначення з відповідальним за базовим порядком (без тимчасових обмінів). */
    public static AssignmentResponse from(RotationSchedule schedule) {
        return from(schedule, schedule.currentResponsible(), null, false);
    }

    /** Призначення з відповідальним, обчисленим з урахуванням тимчасових обмінів поточного циклу. */
    public static AssignmentResponse from(RotationSchedule schedule, UUID currentResponsibleUserId) {
        return from(schedule, currentResponsibleUserId, null, false);
    }

    /** Призначення з дедлайном циклу та ознакою прострочення. */
    public static AssignmentResponse from(RotationSchedule schedule,
                                                UUID currentResponsibleUserId,
                                                Instant dueAt,
                                                boolean overdue) {
        return new AssignmentResponse(
                schedule.choreId(),
                currentResponsibleUserId,
                schedule.currentCycleNumber(),
                schedule.cycleStartedAt(),
                dueAt,
                overdue);
    }
}