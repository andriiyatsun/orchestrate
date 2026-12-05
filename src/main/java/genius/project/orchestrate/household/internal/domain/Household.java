package genius.project.orchestrate.household.internal.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Домогосподарство: ідентифікатор, назва, власник і дата створення.
 * <p>Запис незмінний: зміна власника або назви створює новий об'єкт копією.
 */
public record Household(
    UUID id,
    String name,
    UUID ownerId,
    Instant createdAt
) {
    public boolean isOwnedBy(UUID userId) {
        return ownerId.equals(userId);
    }

    public Household withOwner(UUID newOwnerId) {
        return new Household(id, name, newOwnerId, createdAt);
    }

    /** Копія з новою назвою: сам запис незмінний, тому перейменування створює новий об'єкт. */
    public Household withName(String newName) {
        return new Household(id, newName, ownerId, createdAt);
    }
}