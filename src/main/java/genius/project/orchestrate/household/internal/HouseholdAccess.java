package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.TokenAuthentication;
import genius.project.orchestrate.user.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("householdAccess")
public class HouseholdAccess {

    private final HouseholdClient householdClient;

    public HouseholdAccess(HouseholdClient householdClient) {
        this.householdClient = householdClient;
    }

    public boolean isMember(Authentication authentication, UUID householdId) {
        UUID userId = userIdOf(authentication);
        if (userId == null || householdId == null) {
            return false;
        }
        if (authentication instanceof TokenAuthentication token && token.isMemberOf(householdId)) {
            return true;
        }
        return householdClient.isMember(householdId, userId);
    }

    public boolean hasPermission(Authentication authentication, UUID householdId, String permission) {
        MembershipPermission required = MembershipPermission.valueOf(permission);
        UUID userId = userIdOf(authentication);
        if (userId == null || householdId == null) {
            return false;
        }
        if (authentication instanceof TokenAuthentication token
                && token.permissionsIn(householdId).contains(required.name())) {
            return true;
        }
        return householdClient.hasPermission(householdId, userId, required);
    }

    public boolean isSelf(Authentication authentication, UUID userId) {
        return userId != null && userId.equals(userIdOf(authentication));
    }

    private static UUID userIdOf(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return null;
        }
        return principal.getId();
    }
}
