package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** На один цикл ротації допускається щонайбільше одне виконання, яке не відхилено. */
public class CompletionAlreadyExistsForCycleException extends BusinessRuleViolationException {

    public CompletionAlreadyExistsForCycleException(UUID choreId, int cycleNumber) {
        super("COMPLETION_ALREADY_EXISTS_FOR_CYCLE",
                "Chore '%s' already has a completion for cycle %d; it must be confirmed, rejected or deleted first."
                        .formatted(choreId, cycleNumber));
    }
}