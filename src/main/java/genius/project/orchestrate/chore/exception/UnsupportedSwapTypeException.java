package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

/** Тип обміну не підтримується потоком обмінів (не мало б траплятися). */
public class UnsupportedSwapTypeException extends BusinessRuleViolationException {

    public UnsupportedSwapTypeException(SwapType swapType) {
        super("UNSUPPORTED_SWAP_TYPE",
                "Swap type '%s' is not handled by the swap flow.".formatted(swapType));
    }
}