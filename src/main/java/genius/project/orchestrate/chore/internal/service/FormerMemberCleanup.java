package genius.project.orchestrate.chore.internal.service;

import java.util.UUID;

public interface FormerMemberCleanup {

    void removeFormerMember(UUID choreId, UUID userId);
}
