package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.user.StrongPassword;
import jakarta.validation.constraints.NotBlank;

public record PasswordChangeForm(

        @NotBlank(message = "Поточний пароль є обов’язковим")
        String oldPassword,

        @NotBlank(message = "Новий пароль є обов’язковим")
        @StrongPassword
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
