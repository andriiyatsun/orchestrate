package genius.project.orchestrate.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Дані для зміни пароля: старий пароль перевіряється, новий має ті самі обмеження, що й при реєстрації. */
@Schema(description = "Старий і новий пароль користувача")
public record PasswordChangeRequest(

        @Schema(description = "Поточний пароль", example = "correct-horse-battery",
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "oldPassword must not be blank")
        String oldPassword,

        @Schema(description = "Новий пароль (8–128 символів)", example = "new-correct-horse-battery",
                minLength = 8, maxLength = 128, accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "newPassword must not be blank")
        @Size(min = 8, max = 128, message = "newPassword must be between 8 and 128 characters")
        String newPassword
) {

    @Override
    public String toString() {
        return "PasswordChangeRequest[oldPassword=***, newPassword=***]";
    }
}