package genius.project.orchestrate.household.exception;

import genius.project.orchestrate.common.exception.ForbiddenException;
import genius.project.orchestrate.household.MembershipPermission;

import java.util.Set;
import java.util.UUID;

public class PermissionEscalationException extends ForbiddenException {
    public PermissionEscalationException(UUID householdId, UUID userId, Set<MembershipPermission> permissions) {
        super("PERMISSION_ESCALATION_NOT_ALLOWED",
                "User '%s' cannot grant or revoke permissions %s in household '%s' without holding them"
                        .formatted(userId, permissions, householdId));
    }
}
