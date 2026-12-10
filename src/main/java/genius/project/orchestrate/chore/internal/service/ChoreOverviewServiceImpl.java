package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreOverviewService;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.AwaitingConfirmation;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.MyChore;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.UpcomingTurn;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
class ChoreOverviewServiceImpl implements ChoreOverviewService {

    private final ChoreRepository choreRepository;
    private final RotationRepository rotationRepository;
    private final ScheduledSwapRepository scheduledSwapRepository;
    private final ChoreCompletionRepository completionRepository;
    private final HouseholdClient householdClient;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    ChoreOverviewServiceImpl(ChoreRepository choreRepository,
                             RotationRepository rotationRepository,
                             ScheduledSwapRepository scheduledSwapRepository,
                             ChoreCompletionRepository completionRepository,
                             HouseholdClient householdClient,
                             CurrentUserProvider currentUserProvider,
                             Clock clock) {
        this.choreRepository = choreRepository;
        this.rotationRepository = rotationRepository;
        this.scheduledSwapRepository = scheduledSwapRepository;
        this.completionRepository = completionRepository;
        this.householdClient = householdClient;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, HouseholdChoresOverview> overviewForCurrentUser(Collection<UUID> householdIds) {
        UUID userId = currentUserProvider.getUserId();
        Map<UUID, HouseholdChoresOverview> result = new LinkedHashMap<>();
        for (UUID householdId : householdIds) {
            if (householdClient.isMember(householdId, userId)) {
                result.put(householdId, overviewOf(householdId, userId));
            }
        }
        return result;
    }

    private HouseholdChoresOverview overviewOf(UUID householdId, UUID userId) {
        List<ChoreWithParticipants> chores = choreRepository.findAllWithParticipants(householdId);
        if (chores.isEmpty()) {
            return HouseholdChoresOverview.empty(householdId);
        }
        Map<UUID, Chore> choresById = chores.stream()
                .collect(Collectors.toMap(c -> c.chore().id(), ChoreWithParticipants::chore));
        List<UUID> choreIds = List.copyOf(choresById.keySet());
        Map<UUID, RotationSchedule> schedules = rotationRepository.findAllByChoreIds(choreIds).stream()
                .collect(Collectors.toMap(RotationSchedule::choreId, Function.identity()));
        Map<UUID, List<ScheduledSwap>> swaps = scheduledSwapRepository.findByChoreIds(choreIds).stream()
                .collect(Collectors.groupingBy(ScheduledSwap::choreId));

        List<UpcomingTurn> upcoming = chores.stream()
                .filter(c -> c.participants().stream().anyMatch(p -> p.userId().equals(userId)))
                .map(c -> upcomingTurn(c.chore(), schedules.get(c.chore().id()),
                        swaps.getOrDefault(c.chore().id(), List.of()), userId))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(UpcomingTurn::expectedAt).thenComparing(UpcomingTurn::choreName))
                .toList();

        List<MyChore> myChores = chores.stream()
                .filter(c -> c.participants().stream().anyMatch(p -> p.userId().equals(userId)))
                .map(ChoreWithParticipants::chore)
                .sorted(Comparator.comparing(Chore::name))
                .map(chore -> new MyChore(chore.id(), chore.name(), upcoming.stream()
                        .anyMatch(turn -> turn.choreId().equals(chore.id()) && turn.now())))
                .toList();

        List<AwaitingConfirmation> awaiting = completionRepository.findPendingByChoreIds(choreIds).stream()
                .filter(completion -> userId.equals(completion.completedByUserId()))
                .sorted(Comparator.comparing(ChoreCompletion::completedAt).reversed())
                .map(completion -> new AwaitingConfirmation(completion.choreId(),
                        choresById.get(completion.choreId()).name(), completion.completedAt()))
                .toList();

        return new HouseholdChoresOverview(householdId, myChores, awaiting, upcoming);
    }

    private Optional<UpcomingTurn> upcomingTurn(Chore chore, RotationSchedule schedule,
                                                List<ScheduledSwap> swaps, UUID userId) {
        if (schedule == null || schedule.isEmpty() || !schedule.baseOrder().contains(userId)) {
            return Optional.empty();
        }
        int queueSize = schedule.baseOrder().size();
        for (int position = 0; position < queueSize * 2; position++) {
            int cycle = schedule.currentCycleNumber() + position;
            List<ScheduledSwap> cycleSwaps = swaps.stream().filter(swap -> swap.cycleNumber() == cycle).toList();
            if (userId.equals(schedule.responsibleAtCycle(cycle, cycleSwaps))) {
                Instant expected = schedule.cycleStartedAt()
                        .plus(Duration.ofDays((long) chore.recurrenceDays() * position));
                Instant now = clock.instant();
                return Optional.of(new UpcomingTurn(chore.id(), chore.name(), position, queueSize,
                        expected.isBefore(now) ? now : expected));
            }
        }
        return Optional.empty();
    }
}
