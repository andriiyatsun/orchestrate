package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** Відмітити виконання може лише поточний відповідальний за цикл. */
public class NotCurrentResponsibleException extends BusinessRuleViolationException {

    public NotCurrentResponsibleException(UUID userId) {
        super("NOT_CURRENT_RESPONSIBLE",
                "User '%s' is not the current responsible for this chore's cycle.".formatted(userId));
    }
}