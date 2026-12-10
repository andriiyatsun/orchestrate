package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.ChoreProposalResponse;
import genius.project.orchestrate.chore.dto.ChoreResponse;

import java.util.List;
import java.util.UUID;

public interface ChoreProposalService {

    ChoreProposalResponse propose(UUID householdId, String name, String description, int recurrenceDays,
                                  boolean requiresConfirmation, ChoreDifficulty difficulty);

    List<ChoreProposalResponse> listPending(UUID householdId);

    List<ChoreProposalResponse> listOwn(UUID householdId);

    ChoreResponse accept(UUID householdId, UUID proposalId);

    ChoreProposalResponse reject(UUID householdId, UUID proposalId);
}
