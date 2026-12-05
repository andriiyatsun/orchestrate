package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

/** Виконавець не може підтвердити або відхилити власне виконання. */
public class SelfConfirmationNotAllowedException extends BusinessRuleViolationException {

    public SelfConfirmationNotAllowedException() {
        super("SELF_CONFIRMATION_NOT_ALLOWED",
                "A member cannot confirm or reject their own completion.");
    }
}