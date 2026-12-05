package genius.project.orchestrate.chore.exception;

import genius.project.orchestrate.common.exception.ForbiddenException;

import java.util.UUID;

public class CompletionDeletionForbiddenException extends ForbiddenException {

    public CompletionDeletionForbiddenException(UUID completionId, UUID userId) {
        super("COMPLETION_DELETE_FORBIDDEN",
                "User '%s' is neither the performer of completion '%s' nor has MANAGE_CHORES"
                        .formatted(userId, completionId));
    }
}
