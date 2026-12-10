package genius.project.orchestrate.notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationInbox {

    void send(UUID userId, UUID householdId, NotificationType type, String title, String message, String link);

    long unreadCount(UUID userId);

    List<InboxNotification> recent(UUID userId, int limit);

    Optional<String> open(UUID userId, UUID notificationId);

    int markAllRead(UUID userId);
}
