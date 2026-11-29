package genius.project.orchestrate.aianalysis.dto;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Структурований результат аналізу фото кімнати")
public record RoomAnalysisResult(

        @Schema(description = "Чи придатне фото для аналізу", example = "USABLE")
        @NotNull(message = "photoStatus is required")
        PhotoStatus photoStatus,

        @Schema(description = "Основна зона на фото; OTHER, якщо фото непридатне", example = "KITCHEN")
        @NotNull(message = "dominantZone is required")
        RoomZone dominantZone,

        @Schema(description = "Короткий опис того, що видно на фото", example = "Кухня з невимитим посудом у мийці",
                maxLength = 500)
        @NotBlank(message = "summary must not be blank")
        @Size(max = 500, message = "summary must be at most 500 characters")
        String summary,

        @Schema(description = "Запропоновані обов'язки; порожній список, якщо фото непридатне")
        @NotNull(message = "suggestions is required")
        @Size(max = 8, message = "suggestions must contain at most 8 items")
        List<@Valid ChoreSuggestion> suggestions
) {
    public RoomAnalysisResult {
        suggestions = suggestions == null ? null : List.copyOf(suggestions);
    }
}
