package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.CompletionResponse;

import java.util.List;
import java.util.UUID;

public interface ChoreCompletionService {

    CompletionResponse markCompleted(UUID householdId, UUID choreId);

    List<CompletionResponse> listCompletions(UUID householdId, UUID choreId);

    CompletionResponse getCompletion(UUID householdId, UUID choreId, UUID completionId);

    int MAX_REJECTION_COMMENT_LENGTH = 500;

    CompletionResponse decideConfirmation(UUID householdId, UUID choreId, UUID completionId, boolean approved,
                                          String comment);

    void deleteCompletion(UUID householdId, UUID choreId, UUID completionId);
}