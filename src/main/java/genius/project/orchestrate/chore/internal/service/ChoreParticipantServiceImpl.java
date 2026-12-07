package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.exception.AlreadyParticipantException;
import genius.project.orchestrate.chore.exception.ParticipantNotInHouseholdException;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.RequirePermission;
import genius.project.orchestrate.household.RequirePermissionOrSelf;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Реалізація участі в ротації обов'язку: приєднання, додавання адміністратором і вихід.
 * <p>Кожна зміна складається з двох записів — рядка {@code chore_participants} і порядку ротації —
 * тому виконується в одній транзакції. Конфлікт версій розкладу відкочує обидва записи.
 * <p>Клас також реалізує публічний {@link ChoreClient}: читацькі методи про відповідального й
 * виконання враховують тимчасові обміни поточного циклу.
 */
@Service
class ChoreParticipantServiceImpl implements ChoreParticipantService, ChoreClient, FormerMemberCleanup {

    private static final Logger log = LoggerFactory.getLogger(ChoreParticipantServiceImpl.class);

    private final ChoreRepository choreRepository;
    private final ChoreParticipantRepository participantRepository;
    private final ChoreCompletionRepository completionRepository;
    private final ScheduledSwapRepository scheduledSwapRepository;
    private final RotationService rotationService;
    private final HouseholdClient householdClient;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;
    private final UserClient userClient;
    private final ChoreHouseholdIndex householdIndex;

    ChoreParticipantServiceImpl(ChoreRepository choreRepository,
                                ChoreParticipantRepository participantRepository,
                                ChoreCompletionRepository completionRepository,
                                ScheduledSwapRepository scheduledSwapRepository,
                                RotationService rotationService,
                                HouseholdClient householdClient,
                                CurrentUserProvider currentUserProvider,
                                Clock clock,
                                UserClient userClient,
                                ChoreHouseholdIndex householdIndex) {
        this.choreRepository = choreRepository;
        this.participantRepository = participantRepository;
        this.completionRepository = completionRepository;
        this.scheduledSwapRepository = scheduledSwapRepository;
        this.rotationService = rotationService;
        this.householdClient = householdClient;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.userClient = userClient;
        this.householdIndex = householdIndex;
    }

    @Override @AuditAction(action = "JOIN_CHORE")
    @RequireMember
    @Transactional
    public ParticipantResponse joinChore(UUID householdId, UUID choreId) {
        UUID userId = currentUserProvider.getUserId();
        ParticipantResponse response = doJoin(getChoreOrThrow(householdId, choreId), userId, false);
        log.info("Participant joined: choreId={}, userId={}", choreId, userId);
        return response;
    }

    @Override @AuditAction(action = "ADD_CHORE_PARTICIPANT")
    @RequirePermission(MembershipPermission.ASSIGN_PARTICIPANTS)
    @Transactional
    public ParticipantResponse addParticipant(UUID householdId, UUID choreId, UUID userId) {
        UUID actorId = currentUserProvider.getUserId();
        ParticipantResponse response = doJoin(getChoreOrThrow(householdId, choreId), userId, true);
        log.info("Participant added: choreId={}, userId={}, by={}", choreId, userId, actorId);
        return response;
    }

    @Override @AuditAction(action = "REMOVE_CHORE_PARTICIPANT")
    @RequirePermissionOrSelf(MembershipPermission.MANAGE_CHORES)
    @Transactional
    public void removeMember(UUID householdId, UUID choreId, UUID userId) {
        UUID actorId = currentUserProvider.getUserId();
        getChoreOrThrow(householdId, choreId);
        doRemove(choreId, userId);
        if (actorId.equals(userId)) {
            log.info("Participant left: choreId={}, userId={}", choreId, actorId);
        } else {
            log.info("Participant removed: choreId={}, userId={}, by={}", choreId, userId, actorId);
        }
    }

    @Override
    @Transactional
    public void removeFormerMember(UUID choreId, UUID userId) {
        getChoreOrThrow(choreId);
        doRemove(choreId, userId);
    }

    @Override
    @RequireMember
    public List<ParticipantResponse> listParticipants(UUID householdId, UUID choreId) {
        getChoreOrThrow(householdId, choreId);
        List<ChoreParticipant> participants = participantRepository.findByChoreId(choreId);
        Map<UUID, String> displayNames = userClient.displayNamesOf(participants.stream()
                .map(ChoreParticipant::userId)
                .toList());
        return participants.stream()
                .map(participant -> ParticipantResponse.from(participant, displayNames))
                .toList();
    }

    @Override
    public boolean isParticipant(UUID choreId, UUID userId) {
        getChoreOrThrow(choreId);
        return participantRepository.existsByChoreIdAndUserId(choreId, userId);
    }

    @Override
    public int currentCycleNumber(UUID choreId) {
        getChoreOrThrow(choreId);
        return rotationService.getSchedule(choreId)
                .map(RotationScheduleResponse::cycleNumber)
                .orElseThrow(() -> ResourceNotFoundException.of("rotationSchedule", choreId));
    }

    @Override
    public Optional<UUID> currentResponsible(UUID choreId) {
        getChoreOrThrow(choreId);
        return rotationService.currentResponsible(choreId);
    }

    @Override
    public UUID baseResponsibleAtCycle(UUID choreId, int cycleNumber) {
        getChoreOrThrow(choreId);
        return rotationService.baseResponsibleAtCycle(choreId, cycleNumber)
                .orElseThrow(() -> ResourceNotFoundException.of("rotationSchedule", choreId));
    }

    @Override
    public String nameOf(UUID choreId) {
        return getChoreOrThrow(choreId).name();
    }

    @Override
    public List<UUID> participantIdsOf(UUID choreId) {
        getChoreOrThrow(choreId);
        return participantRepository.findByChoreId(choreId).stream()
                .map(ChoreParticipant::userId)
                .toList();
    }

    @Override
    public Optional<UUID> householdIdOf(UUID choreId) {
        return householdIndex.householdIdOf(choreId);
    }

    @Override
    public boolean hasPendingCompletionInCurrentCycle(UUID choreId) {
        getChoreOrThrow(choreId);
        return rotationService.getSchedule(choreId)
                .map(RotationScheduleResponse::cycleNumber)
                .map(cycleNumber -> completionRepository.existsPendingForCycle(choreId, cycleNumber))
                .orElse(false);
    }

    @Override
    public boolean hasScheduledSwapInvolving(UUID choreId, int cycleNumber, Set<UUID> userIds) {
        return scheduledSwapRepository.findByChoreIdAndCycleNumber(choreId, cycleNumber).stream()
                .anyMatch(swap -> userIds.contains(swap.fromUserId()) || userIds.contains(swap.toUserId()));
    }

    @Override
    @RequireMember
    public Optional<AssignmentResponse> getCurrentAssignment(UUID householdId, UUID choreId) {
        getChoreOrThrow(householdId, choreId);
        return rotationService.getCurrentAssignment(choreId);
    }

    private ParticipantResponse doJoin(Chore chore, UUID userId, boolean addedByAdmin) {
        UUID choreId = chore.id();

        // Доменне правило: у ротацію обов'язку може ввійти лише учасник його дому.
        if (!householdClient.isMember(chore.householdId(), userId)) {
            throw new ParticipantNotInHouseholdException(userId);
        }

        if (participantRepository.existsByChoreIdAndUserId(choreId, userId)) {
            throw new AlreadyParticipantException(userId);
        }

        ChoreParticipant participant = new ChoreParticipant(choreId, userId, clock.instant(), addedByAdmin);
        participantRepository.save(participant);
        rotationService.addParticipant(choreId, userId);
        return ParticipantResponse.from(participant, userClient.displayNamesOf(List.of(userId)));
    }

    private void doRemove(UUID choreId, UUID userId) {
        if (!participantRepository.existsByChoreIdAndUserId(choreId, userId)) {
            throw ResourceNotFoundException.of("participant", userId);
        }

        participantRepository.deleteByChoreIdAndUserId(choreId, userId);
        rotationService.removeParticipant(choreId, userId);
    }

    private Chore getChoreOrThrow(UUID householdId, UUID choreId) {
        return choreRepository.findById(choreId)
                .filter(chore -> chore.householdId().equals(householdId))
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }

    private Chore getChoreOrThrow(UUID choreId) {
        return choreRepository.findById(choreId)
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }
}