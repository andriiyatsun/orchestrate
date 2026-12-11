package genius.project.orchestrate.notification;

import java.time.Instant;
import java.util.UUID;

public record InboxNotification(
        UUID id,
        UUID householdId,
        NotificationType type,
        String title,
        String message,
        String link,
        Instant createdAt,
        boolean read
) {
}
