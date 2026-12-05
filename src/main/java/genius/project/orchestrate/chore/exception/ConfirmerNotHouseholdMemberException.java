package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

import java.util.UUID;

/**
 * Підтверджувати або відхиляти виконання може лише учасник дому цього обов'язку.
 */
public class ConfirmerNotHouseholdMemberException extends BusinessRuleViolationException {

    public ConfirmerNotHouseholdMemberException(UUID userId, UUID householdId) {
        super("CONFIRMER_NOT_HOUSEHOLD_MEMBER",
                "User '%s' is not a member of household '%s' and cannot decide a completion."
                        .formatted(userId, householdId));
    }
}