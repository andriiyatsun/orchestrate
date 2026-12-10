package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.RequirePermission;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
class ChoreLifecycleServiceImpl implements ChoreLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(ChoreLifecycleServiceImpl.class);

    private final ChoreRepository choreRepository;
    private final RotationRepository rotationRepository;
    private final ScheduledSwapRepository scheduledSwapRepository;
    private final ChoreCompletionRepository completionRepository;
    private final UserClient userClient;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;
    private final ChoreHouseholdIndex householdIndex;

    ChoreLifecycleServiceImpl(ChoreRepository choreRepository,
                              RotationRepository rotationRepository,
                              ScheduledSwapRepository scheduledSwapRepository,
                              ChoreCompletionRepository completionRepository,
                              UserClient userClient,
                              Clock clock,
                              CurrentUserProvider currentUserProvider,
                              ChoreHouseholdIndex householdIndex) {
        this.choreRepository = choreRepository;
        this.rotationRepository = rotationRepository;
        this.scheduledSwapRepository = scheduledSwapRepository;
        this.completionRepository = completionRepository;
        this.userClient = userClient;
        this.clock = clock;
        this.currentUserProvider = currentUserProvider;
        this.householdIndex = householdIndex;
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @AuditAction(action = "CREATE_CHORE")
    @Transactional
    public ChoreResponse createChore(UUID householdId, String name, String description,
                                     int recurrenceDays, boolean requiresConfirmation, ChoreDifficulty difficulty) {
        UUID actorId = currentUserProvider.getUserId();
        Chore chore = new Chore(
                UUID.randomUUID(), householdId, name, description,
                recurrenceDays, requiresConfirmation, ChoreDifficulty.orDefault(difficulty), clock.instant());
        Chore saved = choreRepository.save(chore);
        log.info("Chore created: choreId={}, householdId={}, by={}",
                saved.id(), saved.householdId(), actorId);
        return ChoreResponse.from(saved, null, 0, false, false);
    }

    @Override
    @RequireMember
    public List<ChoreResponse> listChores(UUID householdId) {
        List<ChoreWithParticipants> chores = choreRepository.findAllWithParticipants(householdId).stream()
                .sorted(Comparator.comparing(c -> c.chore().createdAt()))
                .toList();
        return toResponses(chores);
    }

    @Override
    @RequireMember
    public ChoreResponse getChore(UUID householdId, UUID choreId) {
        return toResponses(List.of(getOrThrow(householdId, choreId))).getFirst();
    }

    @Override @AuditAction(action = "UPDATE_CHORE")
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @Transactional
    public ChoreResponse updateChore(UUID householdId, UUID choreId, String name, String description,
                                     int recurrenceDays, boolean requiresConfirmation, ChoreDifficulty difficulty) {
        ChoreWithParticipants found = getOrThrow(householdId, choreId);
        UUID actorId = currentUserProvider.getUserId();
        Chore current = found.chore();

        Chore updated = new Chore(
                current.id(), current.householdId(), name, description,
                recurrenceDays, requiresConfirmation, ChoreDifficulty.orDefault(difficulty), current.createdAt());
        Chore saved = choreRepository.save(updated);
        log.info("Chore updated: choreId={}, householdId={}, by={}",
                saved.id(), saved.householdId(), actorId);
        return toResponses(List.of(new ChoreWithParticipants(saved, found.participants()))).getFirst();
    }

    @Override @AuditAction(action = "DELETE_CHORE")
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @Transactional
    public void deleteChore(UUID householdId, UUID choreId) {
        if (choreRepository.findById(choreId).filter(chore -> chore.householdId().equals(householdId)).isEmpty()) {
            throw ResourceNotFoundException.of("chore", choreId);
        }
        UUID actorId = currentUserProvider.getUserId();
        choreRepository.deleteById(choreId);
        householdIndex.forget(choreId);
        log.info("Chore deleted: choreId={}, by={}", choreId, actorId);
    }

    private List<ChoreResponse> toResponses(List<ChoreWithParticipants> chores) {
        if (chores.isEmpty()) {
            return List.of();
        }
        UUID userId = currentUserProvider.getUserId();
        List<UUID> choreIds = chores.stream().map(c -> c.chore().id()).toList();
        Map<UUID, RotationSchedule> schedules = rotationRepository.findAllByChoreIds(choreIds).stream()
                .collect(Collectors.toMap(RotationSchedule::choreId, Function.identity()));
        Map<UUID, List<ScheduledSwap>> swaps = scheduledSwapRepository.findByChoreIds(choreIds).stream()
                .collect(Collectors.groupingBy(ScheduledSwap::choreId));
        Map<UUID, List<ChoreCompletion>> pending = completionRepository.findPendingByChoreIds(choreIds).stream()
                .collect(Collectors.groupingBy(ChoreCompletion::choreId));

        Map<UUID, UUID> responsibles = new HashMap<>();
        schedules.values().stream()
                .filter(schedule -> !schedule.isEmpty())
                .forEach(schedule -> responsibles.put(schedule.choreId(), schedule.responsibleWith(
                        swaps.getOrDefault(schedule.choreId(), List.of()).stream()
                                .filter(swap -> swap.cycleNumber() == schedule.currentCycleNumber())
                                .toList())));
        Map<UUID, String> displayNames = userClient.displayNamesOf(Set.copyOf(responsibles.values()));

        return chores.stream()
                .map(c -> {
                    UUID choreId = c.chore().id();
                    RotationSchedule schedule = schedules.get(choreId);
                    boolean hasPending = schedule != null && pending.getOrDefault(choreId, List.of()).stream()
                            .anyMatch(completion -> Integer.valueOf(schedule.currentCycleNumber())
                                    .equals(completion.cycleNumber()));
                    boolean joined = c.participants().stream()
                            .anyMatch(participant -> participant.userId().equals(userId));
                    return ChoreResponse.from(c.chore(), UserSummary.of(responsibles.get(choreId), displayNames),
                            c.participants().size(), joined, hasPending);
                })
                .toList();
    }

    private ChoreWithParticipants getOrThrow(UUID householdId, UUID choreId) {
        return choreRepository.findByIdWithParticipants(choreId)
                .filter(found -> found.chore().householdId().equals(householdId))
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }
}