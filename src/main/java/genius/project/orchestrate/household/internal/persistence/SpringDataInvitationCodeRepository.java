package genius.project.orchestrate.household.internal.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataInvitationCodeRepository extends JpaRepository<InvitationCodeEntity, String> {

    Optional<InvitationCodeEntity> findByHouseholdId(UUID householdId);

    void deleteByHouseholdId(UUID householdId);

    @Modifying
    @Query("DELETE FROM InvitationCodeEntity c WHERE c.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);

    long countByExpiresAtAfter(Instant now);
}
