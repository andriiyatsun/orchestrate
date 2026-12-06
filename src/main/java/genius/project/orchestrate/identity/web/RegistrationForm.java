package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.user.PasswordPolicy;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationForm(

        @NotBlank(message = "Ім’я є обов’язковим")
        @Size(max = 100, message = "Ім’я має містити не більше 100 символів")
        String displayName,

        @NotBlank(message = "Електронна пошта є обов’язковою")
        @Email(message = "Введіть коректну електронну пошту")
        @Size(max = 254, message = "Електронна пошта має містити не більше 254 символів")
        String email,

        @NotBlank(message = "Пароль є обов’язковим")
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH,
                message = "Пароль має містити від 12 до 128 символів")
        String password
) {

    public static RegistrationForm empty() {
        return new RegistrationForm("", "", "");
    }

    @Override
    public String toString() {
        return "RegistrationForm[displayName=" + displayName + ", email=" + email + ", password=***]";
    }
}
