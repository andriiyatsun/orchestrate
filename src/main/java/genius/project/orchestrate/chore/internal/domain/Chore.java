package genius.project.orchestrate.chore.internal.domain;

import genius.project.orchestrate.chore.ChoreDifficulty;

import java.time.Instant;
import java.util.UUID;

public record Chore(
    UUID id,
    UUID householdId,
    String name,
    String description,
    int recurrenceDays,
    boolean requiresConfirmation,
    ChoreDifficulty difficulty,
    Instant createdAt
) {
}
