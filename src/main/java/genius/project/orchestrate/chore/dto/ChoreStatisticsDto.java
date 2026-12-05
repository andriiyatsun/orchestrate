package genius.project.orchestrate.chore.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Статистика виконань за період у розрізі мешканців і обов'язків.
 * <p>Період: {@code from} включно, {@code to} виключно, за часом виконання. Враховуються лише
 * підтверджені виконання та виконання, що не потребують підтвердження. У списку присутні всі поточні
 * мешканці дому, зокрема з нульовою кількістю. Порядок стабільний: мешканці за {@code userId},
 * обов'язки за {@code choreId}.
 */
@Schema(description = "Статистика виконань за період")
public record ChoreStatisticsDto(
        @Schema(description = "Початок періоду (включно)", example = "2026-10-01T00:00:00Z")
        Instant from,

        @Schema(description = "Кінець періоду (виключно)", example = "2026-11-01T00:00:00Z")
        Instant to,

        @Schema(description = "Розбивка за мешканцями")
        List<MemberStatistics> members
) {

    /** Статистика одного мешканця: загальна кількість і розбивка за обов'язками. */
    @Schema(description = "Статистика мешканця")
    public record MemberStatistics(
            @Schema(description = "Ідентифікатор мешканця", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            UUID userId,

            @Schema(description = "Усього врахованих виконань за період", example = "4")
            long totalCount,

            @Schema(description = "Обов'язки з ненульовою кількістю виконань")
            List<ChoreCount> byChore
    ) {
    }

    /** Кількість виконань одного обов'язку. */
    @Schema(description = "Кількість виконань обов'язку")
    public record ChoreCount(
            @Schema(description = "Ідентифікатор обов'язку", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            UUID choreId,

            @Schema(description = "Назва обов'язку", example = "Сміття")
            String choreName,

            @Schema(description = "Кількість виконань", example = "2")
            long count
    ) {
    }
}