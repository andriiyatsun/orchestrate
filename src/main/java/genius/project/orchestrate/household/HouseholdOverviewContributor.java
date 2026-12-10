package genius.project.orchestrate.household;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface HouseholdOverviewContributor {

    Map<String, Object> overviewAttributes(Collection<UUID> householdIds);
}
