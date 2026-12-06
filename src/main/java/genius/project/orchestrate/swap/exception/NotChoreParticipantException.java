package genius.project.orchestrate.swap.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

public class NotChoreParticipantException extends BusinessRuleViolationException {
    public NotChoreParticipantException(UUID userId, UUID choreId) {
        super("NOT_CHORE_PARTICIPANT",
                "User " + userId + " is not a participant of chore " + choreId);
    }
}
