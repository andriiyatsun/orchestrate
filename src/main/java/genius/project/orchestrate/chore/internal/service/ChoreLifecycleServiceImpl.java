package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.RequirePermission;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
class ChoreLifecycleServiceImpl implements ChoreLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(ChoreLifecycleServiceImpl.class);

    private final ChoreRepository choreRepository;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    ChoreLifecycleServiceImpl(ChoreRepository choreRepository,
                              Clock clock,
                              CurrentUserProvider currentUserProvider) {
        this.choreRepository = choreRepository;
        this.clock = clock;
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @AuditAction(action = "CREATE_CHORE")
    @Transactional
    public ChoreResponse createChore(UUID householdId, String name, String description,
                                     int recurrenceDays, boolean requiresConfirmation) {
        UUID actorId = currentUserProvider.getUserId();
        Chore chore = new Chore(
                UUID.randomUUID(), householdId, name, description,
                recurrenceDays, requiresConfirmation, clock.instant());
        Chore saved = choreRepository.save(chore);
        log.info("Chore created: choreId={}, householdId={}, by={}",
                saved.id(), saved.householdId(), actorId);
        return ChoreResponse.from(saved, true);
    }

    @Override
    @RequireMember
    public List<ChoreResponse> listChores(UUID householdId) {
        return choreRepository.findAllWithParticipants(householdId).stream()
                .sorted(Comparator.comparing(c -> c.chore().createdAt()))
                .map(c -> ChoreResponse.from(c.chore(), c.needsAttention()))
                .toList();
    }

    @Override
    @RequireMember
    public ChoreResponse getChore(UUID householdId, UUID choreId) {
        ChoreWithParticipants found = getOrThrow(householdId, choreId);
        return ChoreResponse.from(found.chore(), found.needsAttention());
    }

    @Override @AuditAction(action = "UPDATE_CHORE")
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @Transactional
    public ChoreResponse updateChore(UUID householdId, UUID choreId, String name, String description,
                                     int recurrenceDays, boolean requiresConfirmation) {
        ChoreWithParticipants found = getOrThrow(householdId, choreId);
        UUID actorId = currentUserProvider.getUserId();
        Chore current = found.chore();

        Chore updated = new Chore(
                current.id(), current.householdId(), name, description,
                recurrenceDays, requiresConfirmation, current.createdAt());
        Chore saved = choreRepository.save(updated);
        log.info("Chore updated: choreId={}, householdId={}, by={}",
                saved.id(), saved.householdId(), actorId);
        return ChoreResponse.from(saved, found.needsAttention());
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
        log.info("Chore deleted: choreId={}, by={}", choreId, actorId);
    }

    private ChoreWithParticipants getOrThrow(UUID householdId, UUID choreId) {
        return choreRepository.findByIdWithParticipants(choreId)
                .filter(found -> found.chore().householdId().equals(householdId))
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }
}