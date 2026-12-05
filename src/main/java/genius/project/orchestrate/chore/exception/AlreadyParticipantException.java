package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** Користувач уже входить до групи виконання цього обов'язку. */
public class AlreadyParticipantException extends BusinessRuleViolationException {

    public AlreadyParticipantException(UUID userId) {
        super("ALREADY_PARTICIPANT",
                "User '%s' has already joined the rotation group for this chore.".formatted(userId));
    }
}