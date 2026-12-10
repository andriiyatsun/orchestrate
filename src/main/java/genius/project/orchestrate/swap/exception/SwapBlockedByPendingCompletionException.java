package genius.project.orchestrate.swap.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/**
 * Постійний обмін, який змінив би відповідального поточного циклу, заборонений, доки в цьому циклі
 * є виконання зі статусом {@code PENDING}: спершу його треба підтвердити або відхилити.
 */
public class SwapBlockedByPendingCompletionException extends BusinessRuleViolationException {

    public SwapBlockedByPendingCompletionException(UUID choreId) {
        super("SWAP_BLOCKED_BY_PENDING_COMPLETION",
                ("Chore '%s' has a pending completion in the current cycle; "
                        + "confirm or reject it before swapping the responsible user.").formatted(choreId));
    }
}