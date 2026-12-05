package genius.project.orchestrate.support;

import genius.project.orchestrate.identity.TokenAuthentication;
import genius.project.orchestrate.user.UserPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SecurityContexts {

    private SecurityContexts() {
    }

    public static void signIn(UUID userId, Map<UUID, List<String>> households) {
        UserPrincipal principal = new UserPrincipal(userId, userId + "@orchestrate.test", "User", null, true);
        Map<String, List<String>> claims = new HashMap<>();
        households.forEach((householdId, permissions) -> claims.put(householdId.toString(), permissions));
        SecurityContextHolder.getContext().setAuthentication(
                new TokenAuthentication(principal, Map.of("households", claims), null));
    }

    public static void signInAsMember(UUID userId, UUID householdId, String... permissions) {
        signIn(userId, Map.of(householdId, Arrays.asList(permissions)));
    }

    public static void signInWithoutHouseholds(UUID userId) {
        signIn(userId, Map.of());
    }

    public static void signOut() {
        SecurityContextHolder.clearContext();
    }
}
