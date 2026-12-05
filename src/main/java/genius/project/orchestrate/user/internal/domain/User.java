package genius.project.orchestrate.user.internal.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Профіль користувача.
 * <p>{@code deletedAt} — позначка анонімізації: видалений користувач лишається в БД, щоб історія
 * виконань і обмінів була читабельною, але вхід для нього закритий, а у списках він не показується.
 */
public record User(
        UUID id,
        String displayName,
        String email,
        Instant createdAt,
        Instant deletedAt
) {

    /** Профіль активного користувача: позначки видалення ще немає. */
    public User(UUID id, String displayName, String email, Instant createdAt) {
        this(id, displayName, email, createdAt, null);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}