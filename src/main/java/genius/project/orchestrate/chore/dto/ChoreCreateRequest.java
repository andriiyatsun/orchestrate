package genius.project.orchestrate.chore.dto;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.validation.ValidRecurrenceDays;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;


@Schema(description = "Дані для створення побутового обов'язку")
public record ChoreCreateRequest(

        @Schema(description = "Назва обов'язку", example = "Винести сміття", maxLength = 120)
        @NotBlank(message = "name must not be blank")
        @Size(max = 120, message = "name must be at most 120 characters")
        String name,

        @Schema(description = "Опис обов'язку", example = "Винести пакети з кухні до баків у дворі до 20:00",
                maxLength = 1000, nullable = true)
        @Size(max = 1000, message = "description must be at most 1000 characters")
        String description,

        @Schema(description = "Інтервал повторення в днях", example = "3", minimum = "1", maximum = "365",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @ValidRecurrenceDays
        Integer recurrenceDays,

        @Schema(description = "Чи потребує виконання підтвердження іншим учасником", example = "true")
        @NotNull(message = "requiresConfirmation is required")
        Boolean requiresConfirmation,

        @Schema(description = "Складність обов'язку; MEDIUM, якщо не вказано", example = "MEDIUM", nullable = true)
        ChoreDifficulty difficulty
) {
}
