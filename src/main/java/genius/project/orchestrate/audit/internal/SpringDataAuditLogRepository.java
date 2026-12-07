package genius.project.orchestrate.audit.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataAuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {

    List<AuditLogEntity> findByActionOrderByOccurredAtDesc(String action);

    List<AuditLogEntity> findByUserIdOrderByOccurredAtDesc(UUID userId);

    List<AuditLogEntity> findBySuccessFalseOrderByOccurredAtDesc();
}
