package genius.project.orchestrate.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Дані для зміни профілю; обмеження ті самі, що й під час реєстрації. */
@Schema(description = "Нові ім'я та електронна пошта користувача")
public record UserUpdateRequest(

        @Schema(description = "Ім'я, що відображається іншим мешканцям", example = "Анна Петренко",
                maxLength = 100)
        @NotBlank(message = "displayName must not be blank")
        @Size(max = 100, message = "displayName must be at most 100 characters")
        String displayName,

        @Schema(description = "Електронна пошта; унікальна в системі (регістр не враховується). "
                + "Після зміни потрібно увійти заново: email є суб'єктом JWT",
                example = "anna.petrenko@example.com", maxLength = 254)
        @NotBlank(message = "email must not be blank")
        @Email(message = "email must be a well-formed email address")
        @Size(max = 254, message = "email must be at most 254 characters")
        String email
) {
}