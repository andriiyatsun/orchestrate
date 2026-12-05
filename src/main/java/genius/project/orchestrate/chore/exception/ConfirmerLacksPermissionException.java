package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.household.MembershipPermission;

import java.util.UUID;

/**
 * Підтверджувати або відхиляти виконання може лише учасник дому з правом
 * {@link MembershipPermission#CONFIRM_COMPLETIONS} (власник має всі права).
 */
public class ConfirmerLacksPermissionException extends BusinessRuleViolationException {

    public ConfirmerLacksPermissionException(UUID userId, UUID householdId) {
        super("CONFIRMER_LACKS_PERMISSION",
                "User '%s' has no %s permission in household '%s'."
                        .formatted(userId, MembershipPermission.CONFIRM_COMPLETIONS, householdId));
    }
}