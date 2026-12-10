package genius.project.orchestrate.chore;

import java.util.UUID;

public record CompletionRejectedEvent(
        UUID householdId,
        UUID choreId,
        String choreName,
        UUID completionId,
        UUID executorId,
        UUID rejectedById,
        String rejectedByName,
        String comment
) {
}
