package genius.project.orchestrate.chore;

import java.util.UUID;

public record ChoreProposalDecidedEvent(
        UUID householdId,
        UUID proposalId,
        String choreName,
        UUID proposedById,
        boolean accepted,
        UUID choreId,
        String decidedByName
) {
}
