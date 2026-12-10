package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.notification.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_notifications")
class UserNotificationEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "household_id")
    private UUID householdId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 1000)
    private String message;

    @Column(length = 300)
    private String link;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    protected UserNotificationEntity() {
    }

    UserNotificationEntity(UUID id, UUID userId, UUID householdId, NotificationType type, String title,
                           String message, String link, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.householdId = householdId;
        this.type = type;
        this.title = title;
        this.message = message;
        this.link = link;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getUserId() { return userId; }
    UUID getHouseholdId() { return householdId; }
    NotificationType getType() { return type; }
    String getTitle() { return title; }
    String getMessage() { return message; }
    String getLink() { return link; }
    Instant getCreatedAt() { return createdAt; }
    Instant getReadAt() { return readAt; }

    void markRead(Instant at) {
        if (readAt == null) {
            readAt = at;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UserNotificationEntity that)) {
            return false;
        }
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return UserNotificationEntity.class.hashCode();
    }
}
