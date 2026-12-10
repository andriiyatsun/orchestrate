package genius.project.orchestrate.chore.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record HouseholdChoresOverview(
        UUID householdId,
        List<MyChore> myChores,
        List<AwaitingConfirmation> awaitingConfirmation,
        List<UpcomingTurn> upcomingTurns
) {

    public HouseholdChoresOverview {
        myChores = List.copyOf(myChores);
        awaitingConfirmation = List.copyOf(awaitingConfirmation);
        upcomingTurns = List.copyOf(upcomingTurns);
    }

    public static HouseholdChoresOverview empty(UUID householdId) {
        return new HouseholdChoresOverview(householdId, List.of(), List.of(), List.of());
    }

    public record MyChore(UUID choreId, String name, boolean myTurnNow) {
    }

    public record AwaitingConfirmation(UUID choreId, String choreName, Instant completedAt) {
    }

    public record UpcomingTurn(UUID choreId, String choreName, int position, int queueSize, Instant expectedAt) {

        public boolean now() {
            return position == 0;
        }
    }
}
