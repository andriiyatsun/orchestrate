package genius.project.orchestrate.identity.dto;

import genius.project.orchestrate.user.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NonNull;

@Schema(description = "Облікові дані для отримання access-токена")
public record LoginRequest(

        @Schema(description = "Email користувача", example = "anna.petrenko@example.com", maxLength = 254)
        @NotBlank(message = "username must not be blank")
        @Size(max = 254, message = "username must be at most 254 characters")
        String username,

        @Schema(description = "Пароль користувача", example = "correct-horse-battery",
                accessMode = Schema.AccessMode.WRITE_ONLY, maxLength = PasswordPolicy.MAX_INPUT_LENGTH)
        @NotBlank(message = "password must not be blank")
        @Size(max = PasswordPolicy.MAX_INPUT_LENGTH, message = "password must be at most 128 characters")
        String password
) {

    @Override
    public @NonNull String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}