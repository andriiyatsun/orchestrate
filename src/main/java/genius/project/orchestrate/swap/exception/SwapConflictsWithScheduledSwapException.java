package genius.project.orchestrate.swap.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/**
 * Прийняття тимчасового обміну конфліктує з уже прийнятим обміном того самого циклу: хтось із пари
 * вже бере участь у відкладеному обміні цього циклу.
 */
public class SwapConflictsWithScheduledSwapException extends BusinessRuleViolationException {

    public SwapConflictsWithScheduledSwapException(UUID choreId, int cycleNumber) {
        super("SWAP_CONFLICTS_WITH_SCHEDULED_SWAP",
                "Chore '%s' already has a scheduled swap involving one of the participants in cycle %d."
                        .formatted(choreId, cycleNumber));
    }
}