package genius.project.orchestrate.user.internal.domain;

import genius.project.orchestrate.user.UserRole;

import java.time.Instant;
import java.util.UUID;

/**
 * Облікові дані для автентифікації.
 * <p>{@code deletedAt} заповнюється після анонімізації: такий користувач не може увійти, навіть якщо
 * якимось чином отримав пароль.
 */
public record UserCredentials(
        UUID id,
        String email,
        String displayName,
        String passwordHash,
        boolean enabled,
        UserRole role,
        Instant deletedAt
) {

    public UserCredentials(UUID id, String email, String displayName, String passwordHash, boolean enabled) {
        this(id, email, displayName, passwordHash, enabled, UserRole.USER, null);
    }

    public UserCredentials(UUID id, String email, String displayName, String passwordHash, boolean enabled,
                           UserRole role) {
        this(id, email, displayName, passwordHash, enabled, role, null);
    }

    public UserCredentials {
        if (role == null) {
            role = UserRole.USER;
        }
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    @Override
    public String toString() {
        return "UserCredentials[id=" + id + ", enabled=" + enabled + ", hasPassword=" + (passwordHash != null)
                + ", role=" + role + ", deleted=" + isDeleted() + "]";
    }
}