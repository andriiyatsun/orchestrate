package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** В обов'язку немає активних учасників: відмітити виконання нікому. */
public class NoActiveAssignmentException extends BusinessRuleViolationException {

    public NoActiveAssignmentException(UUID choreId) {
        super("NO_ACTIVE_ASSIGNMENT",
                "This chore has no active participants; nobody can mark it as done yet. Chore: '%s'."
                        .formatted(choreId));
    }
}