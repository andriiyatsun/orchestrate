package genius.project.orchestrate.household.client;

import java.time.Instant;

public record ActiveInvitationCode(String code, Instant expiresAt) {
}
