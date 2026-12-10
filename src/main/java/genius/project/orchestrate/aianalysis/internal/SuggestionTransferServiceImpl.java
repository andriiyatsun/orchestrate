package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.SuggestionTransferService;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
class SuggestionTransferServiceImpl implements SuggestionTransferService {

    private static final Logger log = LoggerFactory.getLogger(SuggestionTransferServiceImpl.class);

    private final ImageAnalysisService imageAnalysisService;
    private final ChoreLifecycleService choreLifecycleService;
    private final ChoreProposalService choreProposalService;
    private final HouseholdService householdService;
    private final CurrentUserProvider currentUserProvider;

    SuggestionTransferServiceImpl(ImageAnalysisService imageAnalysisService,
                                  ChoreLifecycleService choreLifecycleService,
                                  ChoreProposalService choreProposalService,
                                  HouseholdService householdService,
                                  CurrentUserProvider currentUserProvider) {
        this.imageAnalysisService = imageAnalysisService;
        this.choreLifecycleService = choreLifecycleService;
        this.choreProposalService = choreProposalService;
        this.householdService = householdService;
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    @RequireMember
    @Transactional
    public TransferResult transfer(UUID householdId, UUID analysisId, List<Integer> suggestionIndexes) {
        ImageAnalysisResponse analysis = imageAnalysisService.findAnalysis(householdId, analysisId);
        List<ChoreSuggestion> suggestions = analysis.result().suggestions();
        List<ChoreSuggestion> selected = suggestionIndexes == null ? List.of() : suggestionIndexes.stream()
                .distinct()
                .filter(index -> index != null && index >= 0 && index < suggestions.size())
                .sorted()
                .map(suggestions::get)
                .toList();
        if (selected.isEmpty()) {
            throw new ValidationException("NO_SUGGESTIONS_SELECTED", "No chore suggestions were selected.");
        }
        boolean canManage = householdService.hasPermission(householdId, currentUserProvider.getUserId(),
                MembershipPermission.MANAGE_CHORES);
        for (ChoreSuggestion suggestion : selected) {
            ChoreDifficulty difficulty = ChoreDifficulty.fromEstimatedMinutes(suggestion.estimatedMinutes());
            if (canManage) {
                choreLifecycleService.createChore(householdId, suggestion.name(), suggestion.description(),
                        suggestion.recurrenceDays(), false, difficulty);
            } else {
                choreProposalService.propose(householdId, suggestion.name(), suggestion.description(),
                        suggestion.recurrenceDays(), false, difficulty);
            }
        }
        log.info("Suggestions transferred: analysisId={}, householdId={}, count={}, proposed={}",
                analysisId, householdId, selected.size(), !canManage);
        return new TransferResult(selected.size(), !canManage);
    }
}
