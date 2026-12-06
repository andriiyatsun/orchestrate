package genius.project.orchestrate.household.exception;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;

public class InvitationCodeExpiredException extends BusinessRuleViolationException {
    public InvitationCodeExpiredException() {
        super("INVITATION_CODE_EXPIRED", "Invitation code has expired");
    }
}
