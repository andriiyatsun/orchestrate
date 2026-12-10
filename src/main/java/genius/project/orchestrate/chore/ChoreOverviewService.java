package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.HouseholdChoresOverview;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface ChoreOverviewService {

    Map<UUID, HouseholdChoresOverview> overviewForCurrentUser(Collection<UUID> householdIds);
}
