package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.user.UserAccountSummary;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProfileForm(

        @NotBlank(message = "Ім’я є обов’язковим")
        @Size(max = 100, message = "Ім’я має містити не більше 100 символів")
        String displayName,

        @NotBlank(message = "Електронна пошта є обов’язковою")
        @Email(message = "Введіть коректну електронну пошту")
        @Size(max = 254, message = "Електронна пошта має містити не більше 254 символів")
        String email
) {

    public static ProfileForm of(UserAccountSummary user) {
        return new ProfileForm(user.displayName(), user.email());
    }
}
