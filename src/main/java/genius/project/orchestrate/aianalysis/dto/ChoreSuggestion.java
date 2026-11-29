package genius.project.orchestrate.aianalysis.dto;

import genius.project.orchestrate.aianalysis.RoomZone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Пропозиція обов'язку, отримана з аналізу фото. Поля name, description і recurrenceDays "
        + "збігаються з ChoreCreateRequest")
public record ChoreSuggestion(

        @Schema(description = "Назва обов'язку", example = "Помити посуд", maxLength = 120)
        @NotBlank(message = "name must not be blank")
        @Size(max = 120, message = "name must be at most 120 characters")
        String name,

        @Schema(description = "Опис обов'язку", example = "Помити посуд, що лишився в мийці, і протерти стільницю",
                maxLength = 300)
        @NotBlank(message = "description must not be blank")
        @Size(max = 300, message = "description must be at most 300 characters")
        String description,

        @Schema(description = "Інтервал повторення в днях", example = "1", minimum = "1", maximum = "365")
        @Min(value = 1, message = "recurrenceDays must be at least 1")
        @Max(value = 365, message = "recurrenceDays must be at most 365")
        int recurrenceDays,

        @Schema(description = "Орієнтовний час виконання в хвилинах", example = "20", minimum = "1", maximum = "240")
        @Min(value = 1, message = "estimatedMinutes must be at least 1")
        @Max(value = 240, message = "estimatedMinutes must be at most 240")
        int estimatedMinutes,

        @Schema(description = "Зона, до якої належить обов'язок", example = "KITCHEN")
        @NotNull(message = "zone is required")
        RoomZone zone
) {
}
