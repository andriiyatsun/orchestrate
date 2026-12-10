package genius.project.orchestrate.user.dto;

import genius.project.orchestrate.user.PasswordPolicy;
import genius.project.orchestrate.user.StrongPassword;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Дані для реєстрації нового користувача")
public record UserCreateRequest(

        @Schema(description = "Ім'я, що відображається іншим мешканцям", example = "Анна Петренко",
                maxLength = 100)
        @NotBlank(message = "displayName must not be blank")
        @Size(max = 100, message = "displayName must be at most 100 characters")
        String displayName,

        @Schema(description = "Електронна пошта; унікальна в системі (регістр не враховується)",
                example = "anna.petrenko@example.com", maxLength = 254)
        @NotBlank(message = "email must not be blank")
        @Email(message = "email must be a well-formed email address")
        @Size(max = 254, message = "email must be at most 254 characters")
        String email,

        @Schema(description = "Пароль (8–64 символи, літера, цифра та спеціальний символ). Зберігається лише як Argon2id-хеш і ніколи не повертається в API",
                example = "correct-horse-7", minLength = PasswordPolicy.MIN_LENGTH, maxLength = PasswordPolicy.MAX_LENGTH,
                accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank(message = "password must not be blank")
        @StrongPassword(message = "password must be 8 to 64 characters long and contain a letter, a digit and a special character")
        String password
) {

        @Override
        public String toString() {
                return "UserCreateRequest[displayName=" + displayName + ", email=" + email + ", password=***]";
        }
}
