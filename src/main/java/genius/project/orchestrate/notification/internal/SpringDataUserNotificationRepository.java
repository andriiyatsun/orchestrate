package genius.project.orchestrate.notification.internal;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SpringDataUserNotificationRepository extends JpaRepository<UserNotificationEntity, UUID> {

    long countByUserIdAndReadAtIsNull(UUID userId);

    List<UserNotificationEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Optional<UserNotificationEntity> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("update UserNotificationEntity n set n.readAt = :at where n.userId = :userId and n.readAt is null")
    int markAllRead(@Param("userId") UUID userId, @Param("at") Instant at);
}
