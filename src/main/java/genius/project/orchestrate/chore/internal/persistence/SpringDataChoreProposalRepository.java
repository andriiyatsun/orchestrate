package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ChoreProposalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataChoreProposalRepository extends JpaRepository<ChoreProposalEntity, UUID> {

    List<ChoreProposalEntity> findByHouseholdIdAndStatusOrderByCreatedAtAsc(UUID householdId,
                                                                             ChoreProposalStatus status);

    List<ChoreProposalEntity> findTop10ByHouseholdIdAndProposedByUserIdOrderByCreatedAtDesc(UUID householdId,
                                                                                             UUID proposedByUserId);
}
