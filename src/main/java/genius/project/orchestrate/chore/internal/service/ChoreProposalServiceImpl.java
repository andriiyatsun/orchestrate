package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreProposalDecidedEvent;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.chore.ChoreProposalStatus;
import genius.project.orchestrate.chore.ChoreProposedEvent;
import genius.project.orchestrate.chore.dto.ChoreProposalResponse;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.internal.persistence.ChoreProposalEntity;
import genius.project.orchestrate.chore.internal.persistence.SpringDataChoreProposalRepository;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.RequirePermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
class ChoreProposalServiceImpl implements ChoreProposalService {

    private static final Logger log = LoggerFactory.getLogger(ChoreProposalServiceImpl.class);

    private final SpringDataChoreProposalRepository repository;
    private final ChoreLifecycleService choreLifecycleService;
    private final HouseholdClient householdClient;
    private final UserClient userClient;
    private final CurrentUserProvider currentUserProvider;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    ChoreProposalServiceImpl(SpringDataChoreProposalRepository repository,
                             ChoreLifecycleService choreLifecycleService,
                             HouseholdClient householdClient,
                             UserClient userClient,
                             CurrentUserProvider currentUserProvider,
                             ApplicationEventPublisher eventPublisher,
                             Clock clock) {
        this.repository = repository;
        this.choreLifecycleService = choreLifecycleService;
        this.householdClient = householdClient;
        this.userClient = userClient;
        this.currentUserProvider = currentUserProvider;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @RequireMember
    @AuditAction(action = "PROPOSE_CHORE")
    @Transactional
    public ChoreProposalResponse propose(UUID householdId, String name, String description, int recurrenceDays,
                                         boolean requiresConfirmation, ChoreDifficulty difficulty) {
        UUID proposerId = currentUserProvider.getUserId();
        ChoreProposalEntity saved = repository.save(new ChoreProposalEntity(UUID.randomUUID(), householdId,
                proposerId, name, description, recurrenceDays, requiresConfirmation,
                ChoreDifficulty.orDefault(difficulty), clock.instant()));
        List<UUID> recipients = householdClient.memberIdsOf(householdId).stream()
                .filter(memberId -> !memberId.equals(proposerId))
                .filter(memberId -> householdClient.hasPermission(householdId, memberId,
                        MembershipPermission.MANAGE_CHORES))
                .toList();
        Map<UUID, String> names = userClient.displayNamesOf(Set.of(proposerId));
        eventPublisher.publishEvent(new ChoreProposedEvent(householdId, saved.getId(), saved.getName(),
                proposerId, names.get(proposerId), recipients));
        log.info("Chore proposed: proposalId={}, householdId={}, by={}, recipients={}",
                saved.getId(), householdId, proposerId, recipients.size());
        return toResponses(List.of(saved)).getFirst();
    }

    @Override
    @RequireMember
    public List<ChoreProposalResponse> listPending(UUID householdId) {
        return toResponses(repository.findByHouseholdIdAndStatusOrderByCreatedAtAsc(householdId,
                ChoreProposalStatus.PENDING));
    }

    @Override
    @RequireMember
    public List<ChoreProposalResponse> listOwn(UUID householdId) {
        return toResponses(repository.findTop10ByHouseholdIdAndProposedByUserIdOrderByCreatedAtDesc(householdId,
                currentUserProvider.getUserId()));
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @AuditAction(action = "ACCEPT_CHORE_PROPOSAL")
    @Transactional
    public ChoreResponse accept(UUID householdId, UUID proposalId) {
        ChoreProposalEntity proposal = pendingOrThrow(householdId, proposalId);
        ChoreResponse chore = choreLifecycleService.createChore(householdId, proposal.getName(),
                proposal.getDescription(), proposal.getRecurrenceDays(), proposal.isRequiresConfirmation(),
                proposal.getDifficulty());
        UUID deciderId = currentUserProvider.getUserId();
        proposal.accept(deciderId, clock.instant(), chore.id());
        repository.save(proposal);
        publishDecision(proposal, deciderId);
        log.info("Chore proposal accepted: proposalId={}, choreId={}, by={}", proposalId, chore.id(), deciderId);
        return chore;
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @AuditAction(action = "REJECT_CHORE_PROPOSAL")
    @Transactional
    public ChoreProposalResponse reject(UUID householdId, UUID proposalId) {
        ChoreProposalEntity proposal = pendingOrThrow(householdId, proposalId);
        UUID deciderId = currentUserProvider.getUserId();
        proposal.reject(deciderId, clock.instant());
        ChoreProposalEntity saved = repository.save(proposal);
        publishDecision(saved, deciderId);
        log.info("Chore proposal rejected: proposalId={}, by={}", proposalId, deciderId);
        return toResponses(List.of(saved)).getFirst();
    }

    private void publishDecision(ChoreProposalEntity proposal, UUID deciderId) {
        if (proposal.getProposedByUserId().equals(deciderId)) {
            return;
        }
        String deciderName = userClient.displayNamesOf(Set.of(deciderId)).get(deciderId);
        eventPublisher.publishEvent(new ChoreProposalDecidedEvent(proposal.getHouseholdId(), proposal.getId(),
                proposal.getName(), proposal.getProposedByUserId(),
                proposal.getStatus() == ChoreProposalStatus.ACCEPTED, proposal.getChoreId(), deciderName));
    }

    private ChoreProposalEntity pendingOrThrow(UUID householdId, UUID proposalId) {
        ChoreProposalEntity proposal = repository.findById(proposalId)
                .filter(found -> found.getHouseholdId().equals(householdId))
                .orElseThrow(() -> ResourceNotFoundException.of("chore proposal", proposalId));
        if (proposal.getStatus() != ChoreProposalStatus.PENDING) {
            throw new BusinessRuleViolationException("CHORE_PROPOSAL_ALREADY_DECIDED",
                    "Chore proposal " + proposalId + " has already been decided.");
        }
        return proposal;
    }

    private List<ChoreProposalResponse> toResponses(List<ChoreProposalEntity> proposals) {
        if (proposals.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = userClient.displayNamesOf(proposals.stream()
                .flatMap(proposal -> Stream.of(proposal.getProposedByUserId(), proposal.getDecidedByUserId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return proposals.stream()
                .map(proposal -> new ChoreProposalResponse(
                        proposal.getId(),
                        proposal.getHouseholdId(),
                        UserSummary.of(proposal.getProposedByUserId(), names),
                        proposal.getName(),
                        proposal.getDescription(),
                        proposal.getRecurrenceDays(),
                        proposal.isRequiresConfirmation(),
                        proposal.getDifficulty(),
                        proposal.getStatus(),
                        proposal.getCreatedAt(),
                        UserSummary.of(proposal.getDecidedByUserId(), names),
                        proposal.getDecidedAt(),
                        proposal.getChoreId()))
                .toList();
    }
}
