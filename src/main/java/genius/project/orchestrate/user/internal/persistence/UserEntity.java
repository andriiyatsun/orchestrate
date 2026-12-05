package genius.project.orchestrate.user.internal.persistence;

import genius.project.orchestrate.user.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    private UUID id;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false, length = 254, unique = true)
    private String email;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(nullable = false)
    private boolean enabled = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role = UserRole.USER;

    /** Позначка анонімізації; {@code null} для активного користувача. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected UserEntity() {}

    public UserEntity(UUID id, String displayName, String email, Instant createdAt) {
        this.id = id;
        this.displayName = displayName;
        this.email = email;
        this.createdAt = createdAt;
    }

    public UserEntity(UUID id, String displayName, String email, Instant createdAt,
                      String passwordHash) {
        this(id, displayName, email, createdAt);
        this.passwordHash = passwordHash;
    }

    public UserEntity(UUID id, String displayName, String email, Instant createdAt,
                      String passwordHash, UserRole role) {
        this(id, displayName, email, createdAt, passwordHash);
        this.role = role != null ? role : UserRole.USER;
    }

    public UUID getId() { return id; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public Instant getCreatedAt() { return createdAt; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public boolean isEnabled() { return enabled; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof 
UserEntity
 that)) {
            return false;
        }
        return 
id
 != null && 
id
.equals(that.
getId
());
    }

    @Override
    public int hashCode() {
        return 
UserEntity
.class.hashCode();
    }
}