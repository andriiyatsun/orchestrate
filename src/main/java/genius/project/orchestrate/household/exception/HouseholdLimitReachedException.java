package genius.project.orchestrate.household.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

public class HouseholdLimitReachedException extends BusinessRuleViolationException {
    public HouseholdLimitReachedException(int limit) {
        super("HOUSEHOLD_LIMIT_REACHED", "A user can belong to at most %d households".formatted(limit));
    }
}
