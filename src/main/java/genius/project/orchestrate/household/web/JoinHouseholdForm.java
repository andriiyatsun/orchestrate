package genius.project.orchestrate.household.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JoinHouseholdForm(

        @NotBlank(message = "Введіть код запрошення")
        @Size(max = 32, message = "Код запрошення має містити не більше 32 символів")
        String code
) {

    public static JoinHouseholdForm empty() {
        return new JoinHouseholdForm("");
    }
}
