package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.notification.InboxNotification;
import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.notification.NotificationType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
class JpaNotificationInbox implements NotificationInbox {

    private static final Logger log = LoggerFactory.getLogger(JpaNotificationInbox.class);

    static final int TITLE_LIMIT = 200;
    static final int MESSAGE_LIMIT = 1000;

    private final SpringDataUserNotificationRepository repository;
    private final Clock clock;

    JpaNotificationInbox(SpringDataUserNotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void send(UUID userId, UUID householdId, NotificationType type, String title, String message,
                     String link) {
        UserNotificationEntity saved = repository.save(new UserNotificationEntity(UUID.randomUUID(), userId,
                householdId, type, limit(title, TITLE_LIMIT), limit(message, MESSAGE_LIMIT), link, clock.instant()));
        log.info("Notification stored: notificationId={}, userId={}, type={}", saved.getId(), userId, type);
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InboxNotification> recent(UUID userId, int limit) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(JpaNotificationInbox::toView)
                .toList();
    }

    @Override
    @Transactional
    public Optional<String> open(UUID userId, UUID notificationId) {
        return repository.findByIdAndUserId(notificationId, userId)
                .map(notification -> {
                    notification.markRead(clock.instant());
                    return notification.getLink();
                });
    }

    @Override
    @Transactional
    public int markAllRead(UUID userId) {
        return repository.markAllRead(userId, clock.instant());
    }

    private static InboxNotification toView(UserNotificationEntity entity) {
        return new InboxNotification(entity.getId(), entity.getHouseholdId(), entity.getType(), entity.getTitle(),
                entity.getMessage(), entity.getLink(), entity.getCreatedAt(), entity.getReadAt() != null);
    }

    private static String limit(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max - 1) + "…";
    }
}
