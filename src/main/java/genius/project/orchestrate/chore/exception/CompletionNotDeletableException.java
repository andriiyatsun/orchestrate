package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** Видаляти можна лише виконання у стані {@code PENDING} або {@code REJECTED}. */
public class CompletionNotDeletableException extends BusinessRuleViolationException {

    public CompletionNotDeletableException(UUID completionId, ConfirmationStatus status) {
        super("COMPLETION_NOT_DELETABLE",
                "Completion '%s' has status %s and can no longer be deleted."
                        .formatted(completionId, status));
    }
}