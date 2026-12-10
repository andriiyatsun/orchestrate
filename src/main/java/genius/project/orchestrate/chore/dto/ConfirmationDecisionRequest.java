package genius.project.orchestrate.chore.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Рішення підтверджувача щодо виконання обов'язку")
public record ConfirmationDecisionRequest(
        @Schema(description = "true — підтвердити виконання, false — відхилити", example = "true")
        @NotNull(message = "approved is required")
        Boolean approved,

        @Schema(description = "Коментар до відхилення; виконавець отримає його в сповіщенні", nullable = true,
                example = "Під раковиною лишився брудний посуд", maxLength = 500)
        @Size(max = 500, message = "comment must be at most 500 characters")
        String comment
) {
}
