package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.dto.CompletionResponse;

import java.util.UUID;

public record PendingCompletionRow(ChoreResponse chore, CompletionResponse completion, boolean canDecide) {

    static PendingCompletionRow of(ChoreResponse chore, CompletionResponse completion, UUID currentUserId,
                                   boolean canConfirm) {
        boolean ownCompletion = completion.completedBy() != null
                && currentUserId.equals(completion.completedBy().id());
        return new PendingCompletionRow(chore, completion, canConfirm && !ownCompletion);
    }
}
