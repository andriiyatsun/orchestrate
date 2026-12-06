package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.client.ActiveInvitationCode;
import genius.project.orchestrate.household.internal.repository.HouseholdRepository;
import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.HouseholdCreatedResponse;
import genius.project.orchestrate.household.dto.HouseholdPermissionsResponse;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.household.MemberRemovedFromHousehold;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.RequirePermission;
import genius.project.orchestrate.household.RequirePermissionOrSelf;
import genius.project.orchestrate.household.exception.AlreadyHouseholdMemberException;
import genius.project.orchestrate.household.exception.HouseholdLimitReachedException;
import genius.project.orchestrate.household.exception.CannotRemoveOwnerException;
import genius.project.orchestrate.household.exception.HouseholdNotFoundException;
import genius.project.orchestrate.household.exception.InvitationCodeExpiredException;
import genius.project.orchestrate.household.exception.InvitationCodeNotFoundException;
import genius.project.orchestrate.household.exception.MembershipNotFoundException;
import genius.project.orchestrate.household.exception.NotHouseholdMemberException;
import genius.project.orchestrate.household.exception.NotHouseholdOwnerException;
import genius.project.orchestrate.household.exception.OwnerMustTransferOwnershipException;
import genius.project.orchestrate.household.exception.OwnerPermissionsImmutableException;
import genius.project.orchestrate.household.exception.OwnershipTransferToSelfException;
import genius.project.orchestrate.household.exception.PermissionEscalationException;
import genius.project.orchestrate.household.exception.SelfPermissionChangeException;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.domain.UserHousehold;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import genius.project.orchestrate.audit.AuditAction;

import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
class HouseholdServiceImpl implements HouseholdService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdServiceImpl.class);

    static final Duration INVITATION_CODE_TTL = Duration.ofDays(7);
    static final int MAX_CODE_GENERATION_ATTEMPTS = 5;
    static final int MAX_HOUSEHOLDS_PER_USER = 50;

    private final HouseholdRepository householdRepository;
    private final MembershipRepository membershipRepository;
    private final InvitationCodeRepository invitationCodeRepository;
    private final InvitationCodeGenerator codeGenerator;
    private final UserClient userClient;
    private final CurrentUserProvider currentUserProvider;
    private final ApplicationEventPublisher eventPublisher;
    private final HouseholdDtoMapper dtoMapper;
    private final Clock clock;

    HouseholdServiceImpl(HouseholdRepository householdRepository,
                                MembershipRepository membershipRepository,
                                InvitationCodeRepository invitationCodeRepository,
                                InvitationCodeGenerator codeGenerator,
                                UserClient userClient,
                                CurrentUserProvider currentUserProvider,
                                ApplicationEventPublisher eventPublisher,
                                HouseholdDtoMapper dtoMapper,
                                Clock clock) {
        this.householdRepository = householdRepository;
        this.membershipRepository = membershipRepository;
        this.invitationCodeRepository = invitationCodeRepository;
        this.codeGenerator = codeGenerator;
        this.userClient = userClient;
        this.currentUserProvider = currentUserProvider;
        this.eventPublisher = eventPublisher;
        this.dtoMapper = dtoMapper;
        this.clock = clock;
    }

    @Override @AuditAction(action = "CREATE_HOUSEHOLD")
    @Transactional
    public HouseholdCreatedResponse createHousehold(String name) {
        UUID ownerId = currentUserProvider.getUserId();
        requireUserExists(ownerId);
        requireBelowHouseholdLimit(ownerId);

        Instant now = clock.instant();
        Household household = householdRepository.save(
                new Household(UUID.randomUUID(), name.trim(), ownerId, now));
        membershipRepository.save(new Membership(household.id(), ownerId, MembershipPermission.all(), now));
        // Код запрошення створюється в тій самій транзакції: без нього дім не має сенсу.
        InvitationCode invitationCode = saveNewInvitationCode(household.id(), ownerId, now);
        log.info("Household created: householdId={}, ownerId={}", household.id(), ownerId);
        return dtoMapper.toCreatedResponse(household, invitationCode, namesOf(household.ownerId()));
    }

    @Override
    public List<UUID> memberIdsOf(UUID householdId) {
        return membershipRepository.findByHouseholdId(householdId).stream()
                .map(Membership::userId)
                .toList();
    }

    @Override
    @RequirePermission(MembershipPermission.INVITE_MEMBERS)
    public Optional<ActiveInvitationCode> activeInvitationCode(UUID householdId) {
        return invitationCodeRepository.findByHouseholdId(householdId)
                .filter(code -> !code.isExpiredAt(clock.instant()))
                .map(code -> new ActiveInvitationCode(code.code(), code.expiresAt()));
    }

    @Override @AuditAction(action = "RENAME_HOUSEHOLD")
    @Transactional
    public HouseholdResponse renameHousehold(UUID householdId, String name) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requireOwner(household, actorId);

        Household renamed = householdRepository.save(household.withName(name.trim()));
        log.info("Household renamed: householdId={}, by={}", householdId, actorId);
        return dtoMapper.toResponse(renamed, namesOf(renamed.ownerId()));
    }

    @Override
    @RequireMember
    public HouseholdResponse getHousehold(UUID householdId) {
        Household household = getHouseholdOrThrow(householdId);
        return dtoMapper.toResponse(household, namesOf(household.ownerId()));
    }

    @Override @AuditAction(action = "DELETE_HOUSEHOLD")
    @Transactional
    public void deleteHousehold(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requireOwner(household, actorId);
        removeHouseholdCompletely(householdId);
        log.info("Household deleted: householdId={}, by={}", householdId, actorId);
    }

    @Override @AuditAction(action = "TRANSFER_OWNERSHIP")
    @Transactional
    public HouseholdResponse transferOwnership(UUID householdId, UUID newOwnerUserId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requireOwner(household, actorId);

        if (actorId.equals(newOwnerUserId)) {
            throw new OwnershipTransferToSelfException(householdId);
        }
        Membership newOwnerMembership = membershipRepository.find(householdId, newOwnerUserId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, newOwnerUserId));

        Household updated = householdRepository.save(household.withOwner(newOwnerUserId));
        membershipRepository.save(newOwnerMembership.withPermissions(MembershipPermission.all()));
        log.info("Ownership transferred: householdId={}, from={}, to={}",
                householdId, actorId, newOwnerUserId);
        return dtoMapper.toResponse(updated, namesOf(updated.ownerId()));
    }

    @Override
    @RequireMember
    public List<MembershipResponse> listMembers(UUID householdId) {
        getHouseholdOrThrow(householdId);
        return membersOf(householdId);
    }

    private List<MembershipResponse> membersOf(UUID householdId) {
        List<Membership> members = membershipRepository.findByHouseholdId(householdId).stream()
                .sorted(Comparator.comparing(Membership::joinedAt))
                .toList();
        Map<UUID, String> names = userClient.displayNamesOf(members.stream().map(Membership::userId).toList());
        return members.stream()
                .map(member -> dtoMapper.toResponse(member, names))
                .toList();
    }

    @Override
    @RequireMember
    public MembershipResponse getMember(UUID householdId, UUID userId) {
        getHouseholdOrThrow(householdId);
        return membershipRepository.find(householdId, userId)
                .map(this::toResponse)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_MEMBERS)
    public HouseholdPermissionsResponse getPermissionsSummary(UUID householdId) {
        Household household = getHouseholdOrThrow(householdId);
        return HouseholdPermissionsResponse.from(
                dtoMapper.toResponse(household, namesOf(household.ownerId())), membersOf(householdId));
    }

    @Override @AuditAction(action = "REMOVE_MEMBER")
    @RequirePermissionOrSelf(MembershipPermission.MANAGE_MEMBERS)
    @Transactional
    public void removeMember(UUID householdId, UUID userId, boolean deleteHousehold) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        Membership actor = requireMembership(householdId, actorId);

        if (actorId.equals(userId)) {
            leave(household, actorId, deleteHousehold);
            log.info("Member left household: householdId={}, userId={}", householdId, actorId);
            return;
        }

        if (household.isOwnedBy(userId)) {
            throw new CannotRemoveOwnerException(householdId);
        }
        membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
        membershipRepository.delete(householdId, userId);
        // Дім лишається, тому chore і swap мають прибрати дані колишнього учасника.
        eventPublisher.publishEvent(new MemberRemovedFromHousehold(householdId, userId));
        log.info("Member removed: householdId={}, removedUserId={}, by={}",
                householdId, userId, actorId);
    }

    @Override @AuditAction(action = "UPDATE_PERMISSIONS")
    @RequirePermission(MembershipPermission.MANAGE_MEMBERS)
    @Transactional
    public MembershipResponse updatePermissions(UUID householdId, UUID userId, Set<MembershipPermission> permissions) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        Membership actor = requireMembership(householdId, actorId);

        if (household.isOwnedBy(userId)) {
            throw new OwnerPermissionsImmutableException(householdId);
        }
        if (actorId.equals(userId)) {
            throw new SelfPermissionChangeException(userId);
        }
        Membership target = membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
        requireHeldPermissions(household, actor, target.permissions(), permissions);
        Membership updated = membershipRepository.save(target.withPermissions(permissions));
        log.info("Permissions updated: householdId={}, userId={}, by={}, permissions={}",
                householdId, userId, actorId, updated.permissions());
        return toResponse(updated);
    }

    @Override @AuditAction(action = "CREATE_INVITATION_CODE", logResult = false)
    @RequirePermission(MembershipPermission.INVITE_MEMBERS)
    @Transactional
    public InvitationCodeResponse createInvitationCode(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        getHouseholdOrThrow(householdId);

        InvitationCode code = saveNewInvitationCode(householdId, actorId, clock.instant());
        // The code value itself is never logged: it grants access to the household.
        log.info("Invitation code created: householdId={}, by={}", householdId, actorId);
        return dtoMapper.toResponse(code, namesOf(code.createdByUserId()));
    }

    @Override
    @RequirePermission(MembershipPermission.INVITE_MEMBERS)
    public InvitationCodeResponse getInvitationCode(UUID householdId) {
        getHouseholdOrThrow(householdId);

        return invitationCodeRepository.findByHouseholdId(householdId)
                .filter(c -> !c.isExpiredAt(clock.instant()))
                .map(code -> dtoMapper.toResponse(code, namesOf(code.createdByUserId())))
                .orElseThrow(() -> new InvitationCodeNotFoundException(householdId));
    }

    @Override @AuditAction(action = "REVOKE_INVITATION_CODE")
    @RequirePermission(MembershipPermission.INVITE_MEMBERS)
    @Transactional
    public void revokeInvitationCode(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        getHouseholdOrThrow(householdId);

        if (invitationCodeRepository.findByHouseholdId(householdId).isEmpty()) {
            throw new InvitationCodeNotFoundException(householdId);
        }
        invitationCodeRepository.deleteByHouseholdId(householdId);
        log.info("Invitation code revoked: householdId={}, by={}", householdId, actorId);
    }

    @Override @AuditAction(action = "JOIN_HOUSEHOLD", logParameters = false)
    @Transactional
    public MembershipResponse joinByInvitationCode(String code) {
        UUID userId = currentUserProvider.getUserId();
        requireUserExists(userId);

        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        InvitationCode invitation = invitationCodeRepository.findByCode(normalizedCode)
                .orElseThrow(() -> new InvitationCodeNotFoundException());
        if (invitation.isExpiredAt(clock.instant())) {
            throw new InvitationCodeExpiredException();
        }

        UUID householdId = getHouseholdOrThrow(invitation.householdId()).id();
        if (membershipRepository.find(householdId, userId).isPresent()) {
            throw new AlreadyHouseholdMemberException(householdId, userId);
        }
        requireBelowHouseholdLimit(userId);
        Membership membership = membershipRepository.save(new Membership(
                householdId, userId, MembershipPermission.defaultForNewMember(), clock.instant()));
        log.info("User joined via invitation: householdId={}, userId={}", householdId, userId);
        return toResponse(membership);
    }

    @Override
    public List<UserHouseholdResponse> listHouseholdsOfUser(UUID userId) {
        requireUserExists(userId);
        return membershipRepository.findByUserId(userId).stream()
                .flatMap(m -> householdRepository.findById(m.householdId())
                        .map(h -> new UserHousehold(h, m))
                        .stream())
                .sorted(Comparator.comparing(uh -> uh.membership().joinedAt()))
                .map(dtoMapper::toResponse)
                .toList();
    }

    @Override
    public boolean isMember(UUID householdId, UUID userId) {
        return membershipRepository.find(householdId, userId).isPresent();
    }

    @Override
    public boolean hasPermission(UUID householdId, UUID userId, MembershipPermission permission) {
        return membershipRepository.find(householdId, userId)
                .map(m -> m.has(permission))
                .orElse(false);
    }

    /**
     * Вихід учасника з дому.
     * <p>Власник, у якого є інші учасники, мусить або передати власність, або явно видалити дім
     * ({@code deleteHousehold = true}); без прапорця лишається наявна помилка. Власник-одинак видаляє
     * дім у будь-якому разі. Для не-власника прапорець ігнорується.
     */
    private void leave(Household household, UUID userId, boolean deleteHousehold) {
        if (!household.isOwnedBy(userId)) {
            membershipRepository.delete(household.id(), userId);
            eventPublisher.publishEvent(new MemberRemovedFromHousehold(household.id(), userId));
            return;
        }
        // Власник завжди учасник, тому одне членство означає, що він наодинці.
        if (membershipRepository.findByHouseholdId(household.id()).size() > 1) {
            if (!deleteHousehold) {
                throw new OwnerMustTransferOwnershipException(household.id());
            }
            removeHouseholdCompletely(household.id());
            return;
        }
        removeHouseholdCompletely(household.id());
    }

    private void removeHouseholdCompletely(UUID householdId) {
        invitationCodeRepository.deleteByHouseholdId(householdId);
        membershipRepository.deleteByHouseholdId(householdId);
        householdRepository.deleteById(householdId);
    }

    /** Генерує й зберігає новий код запрошення; спільний шлях для створення дому і явної генерації. */
    private InvitationCode saveNewInvitationCode(UUID householdId, UUID createdByUserId, Instant now) {
        return invitationCodeRepository.save(new InvitationCode(
                generateUniqueCode(), householdId, createdByUserId, now, now.plus(INVITATION_CODE_TTL)));
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
            String code = codeGenerator.generate();
            if (!invitationCodeRepository.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Could not generate a unique invitation code");
    }

    private MembershipResponse toResponse(Membership membership) {
        return dtoMapper.toResponse(membership, namesOf(membership.userId()));
    }

    private Map<UUID, String> namesOf(UUID userId) {
        return userClient.displayNamesOf(List.of(userId));
    }

    private Household getHouseholdOrThrow(UUID householdId) {
        return householdRepository.findById(householdId)
                .orElseThrow(() -> new HouseholdNotFoundException(householdId));
    }

    private Membership requireMembership(UUID householdId, UUID userId) {
        return membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new NotHouseholdMemberException(householdId, userId));
    }

    private void requireOwner(Household household, UUID userId) {
        if (!household.isOwnedBy(userId)) {
            throw new NotHouseholdOwnerException(household.id(), userId);
        }
    }

    private void requireHeldPermissions(Household household, Membership actor,
                                        Set<MembershipPermission> current, Set<MembershipPermission> requested) {
        if (household.isOwnedBy(actor.userId())) {
            return;
        }
        Set<MembershipPermission> changed = EnumSet.noneOf(MembershipPermission.class);
        changed.addAll(current);
        changed.addAll(requested);
        changed.removeIf(permission -> current.contains(permission) == requested.contains(permission));
        changed.removeAll(actor.permissions());
        if (!changed.isEmpty()) {
            throw new PermissionEscalationException(household.id(), actor.userId(), changed);
        }
    }

    private void requireBelowHouseholdLimit(UUID userId) {
        if (membershipRepository.countByUserId(userId) >= MAX_HOUSEHOLDS_PER_USER) {
            throw new HouseholdLimitReachedException(MAX_HOUSEHOLDS_PER_USER);
        }
    }

    private void requireUserExists(UUID userId) {
        if (!userClient.existsById(userId)) {
            throw ResourceNotFoundException.of("user", userId);
        }
    }
}