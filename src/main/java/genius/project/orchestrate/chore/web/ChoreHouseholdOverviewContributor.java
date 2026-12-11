package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreOverviewService;
import genius.project.orchestrate.household.HouseholdOverviewContributor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

@Component
class ChoreHouseholdOverviewContributor implements HouseholdOverviewContributor {

    static final String ATTRIBUTE = "choreOverviews";

    private final ChoreOverviewService choreOverviewService;

    ChoreHouseholdOverviewContributor(ChoreOverviewService choreOverviewService) {
        this.choreOverviewService = choreOverviewService;
    }

    @Override
    public Map<String, Object> overviewAttributes(Collection<UUID> householdIds) {
        return Map.of(ATTRIBUTE, choreOverviewService.overviewForCurrentUser(householdIds));
    }
}
