package genius.project.orchestrate.swap.web;

import genius.project.orchestrate.chore.SwapType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SwapRequestForm(

        @NotNull(message = "Оберіть учасника для обміну")
        UUID receiverUserId,

        @NotNull(message = "Оберіть тип обміну")
        SwapType swapType,

        @Min(value = 1, message = "Номер циклу має бути додатним")
        @Max(value = 100000, message = "Номер циклу завеликий")
        Integer cycleNumber
) {

    public static SwapRequestForm empty() {
        return new SwapRequestForm(null, SwapType.TEMPORARY, null);
    }
}
