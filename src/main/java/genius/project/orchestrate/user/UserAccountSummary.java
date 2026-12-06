package genius.project.orchestrate.user;

import java.util.UUID;

public record UserAccountSummary(UUID id, String displayName, String email) {
}
