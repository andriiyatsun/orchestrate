package genius.project.orchestrate.identity;

import genius.project.orchestrate.user.UserPrincipal;

import java.time.Duration;
import java.util.UUID;

public interface RefreshTokens {

    String INVALID_REFRESH_TOKEN = "INVALID_REFRESH_TOKEN";

    Duration lifetime();

    String issue(UUID userId);

    Rotation rotate(String token);

    void revoke(String token);

    record Rotation(UserPrincipal principal, String refreshToken) {
    }
}
