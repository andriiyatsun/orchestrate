package genius.project.orchestrate.aianalysis;

import java.util.List;
import java.util.UUID;

public interface SuggestionTransferService {

    TransferResult transfer(UUID householdId, UUID analysisId, List<Integer> suggestionIndexes);

    record TransferResult(int transferred, boolean proposed) {
    }
}
