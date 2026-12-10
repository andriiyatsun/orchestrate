package genius.project.orchestrate.chore;

import java.util.List;
import java.util.UUID;

public record ChoreProposedEvent(
        UUID householdId,
        UUID proposalId,
        String choreName,
        UUID proposedById,
        String proposedByName,
        List<UUID> recipientIds
) {
    public ChoreProposedEvent {
        recipientIds = List.copyOf(recipientIds);
    }
}
