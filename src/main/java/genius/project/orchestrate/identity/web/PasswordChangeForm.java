package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.user.PasswordPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeForm(

        @NotBlank(message = "Поточний пароль є обов’язковим")
        String oldPassword,

        @NotBlank(message = "Новий пароль є обов’язковим")
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH,
                message = "Пароль має містити від 12 до 128 символів")
        String newPassword
) {

    public static PasswordChangeForm empty() {
        return new PasswordChangeForm("", "");
    }

    @Override
    public String toString() {
        return "PasswordChangeForm[oldPassword=***, newPassword=***]";
    }
}
