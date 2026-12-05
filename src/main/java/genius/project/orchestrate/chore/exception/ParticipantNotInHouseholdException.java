package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/** До групи виконання може ввійти лише учасник домогосподарства цього обов'язку. */
public class ParticipantNotInHouseholdException extends BusinessRuleViolationException {

    public ParticipantNotInHouseholdException(UUID userId) {
        super("NOT_HOUSEHOLD_MEMBER",
                "User '%s' is not a member of the chore's household.".formatted(userId));
    }
}