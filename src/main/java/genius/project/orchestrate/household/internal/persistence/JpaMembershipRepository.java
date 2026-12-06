package genius.project.orchestrate.household.internal.persistence;

import genius.project.orchestrate.household.internal.domain.Membership;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link MembershipRepository}.
 * <p>Нове членство додається в колекцію дому, щоб його зберіг каскад, а наявне змінюється через
 * dirty checking: {@code save()} змержив би сутність із присвоєним ключем у другу копію.
 * Видалення — через {@code orphanRemoval} колекції дому, разом із правами учасника.
 */
@Repository
class JpaMembershipRepository implements MembershipRepository {

    private final SpringDataMembershipRepository membershipRepository;
    private final SpringDataHouseholdRepository householdRepository;
    private final HouseholdPersistenceMapper mapper;

    JpaMembershipRepository(SpringDataMembershipRepository membershipRepository,
                            SpringDataHouseholdRepository householdRepository,
                            HouseholdPersistenceMapper mapper) {
        this.membershipRepository = membershipRepository;
        this.householdRepository = householdRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public Membership save(Membership membership) {
        MembershipEntity entity = membershipRepository
                .findWithPermissions(membership.householdId(), membership.userId())
                .map(existing -> {
                    existing.replacePermissions(membership.permissions());
                    return existing;
                })
                .orElseGet(() -> newMembership(membership));
        return mapper.toDomain(entity);
    }

    private MembershipEntity newMembership(Membership membership) {
        HouseholdEntity household = householdRepository.getReferenceById(membership.householdId());
        MembershipEntity entity = new MembershipEntity(
                household,
                new MembershipId(membership.householdId(), membership.userId()),
                membership.permissions(),
                membership.joinedAt());
        household.getMemberships().add(entity);
        return entity;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Membership> find(UUID householdId, UUID userId) {
        return membershipRepository.findWithPermissions(householdId, userId).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Membership> findByHouseholdId(UUID householdId) {
        return membershipRepository.findAllByHouseholdIdWithPermissions(householdId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Membership> findByUserId(UUID userId) {
        return membershipRepository.findAllByUserIdWithPermissions(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByUserId(UUID userId) {
        return membershipRepository.countByUserId(userId);
    }

    @Override
    @Transactional
    public void delete(UUID householdId, UUID userId) {
        householdRepository.findById(householdId).ifPresent(household ->
                household.getMemberships().removeIf(m -> m.getId().getUserId().equals(userId)));
    }

    @Override
    @Transactional
    public void deleteByHouseholdId(UUID householdId) {
        householdRepository.findById(householdId).ifPresent(household -> household.getMemberships().clear());
    }
}