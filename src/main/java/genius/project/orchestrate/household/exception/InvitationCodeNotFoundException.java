package genius.project.orchestrate.household.exception;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class InvitationCodeNotFoundException extends ResourceNotFoundException {
    public InvitationCodeNotFoundException() {
        super("INVITATION_CODE_NOT_FOUND", "Invitation code does not exist");
    }

    public InvitationCodeNotFoundException(UUID householdId) {
        super("INVITATION_CODE_NOT_FOUND",
                "Household '%s' has no active invitation code".formatted(householdId));
    }
}
