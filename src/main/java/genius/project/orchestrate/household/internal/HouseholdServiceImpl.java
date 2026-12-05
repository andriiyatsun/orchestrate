package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.HouseholdRepository;
import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.exception.AlreadyHouseholdMemberException;
import genius.project.orchestrate.household.exception.CannotRemoveOwnerException;
import genius.project.orchestrate.household.exception.HouseholdNotFoundException;
import genius.project.orchestrate.household.exception.InvitationCodeExpiredException;
import genius.project.orchestrate.household.exception.InvitationCodeNotFoundException;
import genius.project.orchestrate.household.exception.MembershipNotFoundException;
import genius.project.orchestrate.household.exception.MissingPermissionException;
import genius.project.orchestrate.household.exception.NotHouseholdMemberException;
import genius.project.orchestrate.household.exception.NotHouseholdOwnerException;
import genius.project.orchestrate.household.exception.OwnerMustTransferOwnershipException;
import genius.project.orchestrate.household.exception.OwnerPermissionsImmutableException;
import genius.project.orchestrate.household.exception.OwnershipTransferToSelfException;
import genius.project.orchestrate.household.exception.SelfPermissionChangeException;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.domain.UserHousehold;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import genius.project.orchestrate.audit.AuditAction;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class HouseholdServiceImpl implements HouseholdService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdServiceImpl.class);

    static final Duration INVITATION_CODE_TTL = Duration.ofDays(7);
    static final int MAX_CODE_GENERATION_ATTEMPTS = 5;

    private final HouseholdRepository householdRepository;
    private final MembershipRepository membershipRepository;
    private final InvitationCodeRepository invitationCodeRepository;
    private final InvitationCodeGenerator codeGenerator;
    private final UserClient userClient;
    private final CurrentUserProvider currentUserProvider;

    public HouseholdServiceImpl(HouseholdRepository householdRepository,
                                MembershipRepository membershipRepository,
                                InvitationCodeRepository invitationCodeRepository,
                                InvitationCodeGenerator codeGenerator,
                                UserClient userClient,
                                CurrentUserProvider currentUserProvider) {
        this.householdRepository = householdRepository;
        this.membershipRepository = membershipRepository;
        this.invitationCodeRepository = invitationCodeRepository;
        this.codeGenerator = codeGenerator;
        this.userClient = userClient;
        this.currentUserProvider = currentUserProvider;
    }

    @Override @AuditAction(action = "CREATE_HOUSEHOLD")
    public Household createHousehold(String name) {
        UUID ownerId = currentUserProvider.getUserId();
        requireUserExists(ownerId);

        Instant now = Instant.now();
        Household household = householdRepository.save(
                new Household(UUID.randomUUID(), name.trim(), ownerId, now));
        membershipRepository.save(new Membership(household.id(), ownerId, MembershipPermission.all(), now));
        log.info("Household created: householdId={}, ownerId={}", household.id(), ownerId);
        return household;
    }

    @Override
    public Household getHousehold(UUID householdId) {
        Household household = getHouseholdOrThrow(householdId);
        requireMembership(householdId, currentUserProvider.getUserId());
        return household;
    }

    @Override @AuditAction(action = "DELETE_HOUSEHOLD")
    public void deleteHousehold(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requireOwner(household, actorId);
        removeHouseholdCompletely(householdId);
        log.info("Household deleted: householdId={}, by={}", householdId, actorId);
    }

    @Override @AuditAction(action = "TRANSFER_OWNERSHIP")
    public Household transferOwnership(UUID householdId, UUID newOwnerUserId) {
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
        return updated;
    }

    @Override
    public List<Membership> listMembers(UUID householdId) {
        getHouseholdOrThrow(householdId);
        requireMembership(householdId, currentUserProvider.getUserId());
        return membershipRepository.findByHouseholdId(householdId).stream()
                .sorted(Comparator.comparing(Membership::joinedAt))
                .toList();
    }

    @Override
    public Membership getMember(UUID householdId, UUID userId) {
        getHouseholdOrThrow(householdId);
        requireMembership(householdId, currentUserProvider.getUserId());
        return membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
    }

    @Override @AuditAction(action = "REMOVE_MEMBER")
    public void removeMember(UUID householdId, UUID userId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        Membership actor = requireMembership(householdId, actorId);

        if (actorId.equals(userId)) {
            leave(household, actorId);
            log.info("Member left household: householdId={}, userId={}", householdId, actorId);
            return;
        }

        requirePermission(household, actor, MembershipPermission.MANAGE_MEMBERS);
        if (household.isOwnedBy(userId)) {
            throw new CannotRemoveOwnerException(householdId);
        }
        membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
        membershipRepository.delete(householdId, userId);
        log.info("Member removed: householdId={}, removedUserId={}, by={}",
                householdId, userId, actorId);
    }

    @Override @AuditAction(action = "UPDATE_PERMISSIONS")
    public Membership updatePermissions(UUID householdId, UUID userId, Set<MembershipPermission> permissions) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        Membership actor = requireMembership(householdId, actorId);
        requirePermission(household, actor, MembershipPermission.MANAGE_MEMBERS);

        if (household.isOwnedBy(userId)) {
            throw new OwnerPermissionsImmutableException(householdId);
        }
        if (actorId.equals(userId)) {
            throw new SelfPermissionChangeException(userId);
        }
        Membership target = membershipRepository.find(householdId, userId)
                .orElseThrow(() -> new MembershipNotFoundException(householdId, userId));
        Membership updated = membershipRepository.save(target.withPermissions(permissions));
        log.info("Permissions updated: householdId={}, userId={}, by={}, permissions={}",
                householdId, userId, actorId, updated.permissions());
        return updated;
    }

    @Override @AuditAction(action = "CREATE_INVITATION_CODE", logResult = false)
    public InvitationCode createInvitationCode(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requirePermission(household, requireMembership(householdId, actorId), MembershipPermission.INVITE_MEMBERS);

        Instant now = Instant.now();
        InvitationCode code = invitationCodeRepository.save(new InvitationCode(
                generateUniqueCode(), householdId, actorId, now, now.plus(INVITATION_CODE_TTL)));
        // The code value itself is never logged: it grants access to the household.
        log.info("Invitation code created: householdId={}, by={}", householdId, actorId);
        return code;
    }

    @Override
    public InvitationCode getInvitationCode(UUID householdId) {
        Household household = getHouseholdOrThrow(householdId);
        requirePermission(household, requireMembership(householdId, currentUserProvider.getUserId()),
                MembershipPermission.INVITE_MEMBERS);

        return invitationCodeRepository.findByHouseholdId(householdId)
                .filter(c -> !c.isExpiredAt(Instant.now()))
                .orElseThrow(() -> new InvitationCodeNotFoundException(householdId));
    }

    @Override @AuditAction(action = "REVOKE_INVITATION_CODE")
    public void revokeInvitationCode(UUID householdId) {
        UUID actorId = currentUserProvider.getUserId();
        Household household = getHouseholdOrThrow(householdId);
        requirePermission(household, requireMembership(householdId, actorId),
                MembershipPermission.INVITE_MEMBERS);

        if (invitationCodeRepository.findByHouseholdId(householdId).isEmpty()) {
            throw new InvitationCodeNotFoundException(householdId);
        }
        invitationCodeRepository.deleteByHouseholdId(householdId);
        log.info("Invitation code revoked: householdId={}, by={}", householdId, actorId);
    }

    @Override @AuditAction(action = "JOIN_HOUSEHOLD", logParameters = false)
    public Membership joinByInvitationCode(String code) {
        UUID userId = currentUserProvider.getUserId();
        requireUserExists(userId);

        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        InvitationCode invitation = invitationCodeRepository.findByCode(normalizedCode)
                .orElseThrow(() -> new InvitationCodeNotFoundException(normalizedCode));
        if (invitation.isExpiredAt(Instant.now())) {
            throw new InvitationCodeExpiredException(normalizedCode);
        }

        UUID householdId = getHouseholdOrThrow(invitation.householdId()).id();
        if (membershipRepository.find(householdId, userId).isPresent()) {
            throw new AlreadyHouseholdMemberException(householdId, userId);
        }
        Membership membership = membershipRepository.save(new Membership(
                householdId, userId, MembershipPermission.defaultForNewMember(), Instant.now()));
        log.info("User joined via invitation: householdId={}, userId={}", householdId, userId);
        return membership;
    }

    @Override
    public List<UserHousehold> listHouseholdsOfUser(UUID userId) {
        requireUserExists(userId);
        return membershipRepository.findByUserId(userId).stream()
                .flatMap(m -> householdRepository.findById(m.householdId())
                        .map(h -> new UserHousehold(h, m))
                        .stream())
                .sorted(Comparator.comparing(uh -> uh.membership().joinedAt()))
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

    private void leave(Household household, UUID userId) {
        if (!household.isOwnedBy(userId)) {
            membershipRepository.delete(household.id(), userId);
            return;
        }
        // The owner is always a member, so a single membership means the owner is alone.
        if (membershipRepository.findByHouseholdId(household.id()).size() > 1) {
            throw new OwnerMustTransferOwnershipException(household.id());
        }
        removeHouseholdCompletely(household.id());
    }

    private void removeHouseholdCompletely(UUID householdId) {
        invitationCodeRepository.deleteByHouseholdId(householdId);
        membershipRepository.deleteByHouseholdId(householdId);
        householdRepository.deleteById(householdId);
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

    private void requirePermission(Household household, Membership actor, MembershipPermission permission) {
        if (!household.isOwnedBy(actor.userId()) && !actor.has(permission)) {
            throw new MissingPermissionException(household.id(), actor.userId(), permission);
        }
    }

    private void requireUserExists(UUID userId) {
        if (!userClient.existsById(userId)) {
            throw ResourceNotFoundException.of("user", userId);
        }
    }
}