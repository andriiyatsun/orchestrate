package genius.project.orchestrate.household.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Дані для перейменування домогосподарства; назва перевіряється так само, як під час створення. */
@Schema(description = "Нова назва домогосподарства")
public record HouseholdRenameRequest(
        @Schema(description = "Нова назва", example = "Квартира на Подолі", maxLength = 120)
        @NotBlank(message = "name must not be blank")
        @Size(max = 120, message = "name must be at most 120 characters")
        String name
) {
}