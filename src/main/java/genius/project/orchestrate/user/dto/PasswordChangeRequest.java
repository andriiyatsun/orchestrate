package genius.project.orchestrate.user.dto;

import genius.project.orchestrate.user.PasswordPolicy;
import genius.project.orchestrate.user.StrongPassword;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Дані для зміни пароля: старий пароль перевіряється, новий має ті самі обмеження, що й при реєстрації. */
@Schema(description = "Старий і новий пароль користувача")
public record PasswordChangeRequest(

        @Schema(description = "Поточний пароль", example = "correct-horse-battery",
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "oldPassword must not be blank")
        String oldPassword,

        @Schema(description = "Новий пароль (8–64 символи, літера, цифра та спеціальний символ)", example = "new-correct-horse-8",
                minLength = PasswordPolicy.MIN_LENGTH, maxLength = PasswordPolicy.MAX_LENGTH, accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "newPassword must not be blank")
        @StrongPassword(message = "newPassword must be 8 to 64 characters long and contain a letter, a digit and a special character")
        String newPassword
) {

    @Override
    public String toString() {
        return "PasswordChangeRequest[oldPassword=***, newPassword=***]";
    }
}