package genius.project.orchestrate.household.internal.persistence;

import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link InvitationCodeRepository}.
 * <p>У домі одночасно лише один активний код: новий код замінює попередній. Оскільки Hibernate
 * виконує INSERT раніше за DELETE, старий код видаляється з {@code flush()} до вставки нового —
 * інакше {@code uq_invitation_codes_household} відхилив би рядок.
 */
@Repository
class JpaInvitationCodeRepository implements InvitationCodeRepository {

    private final SpringDataInvitationCodeRepository codeRepository;
    private final SpringDataHouseholdRepository householdRepository;
    private final HouseholdPersistenceMapper mapper;

    JpaInvitationCodeRepository(SpringDataInvitationCodeRepository codeRepository,
                                SpringDataHouseholdRepository householdRepository,
                                HouseholdPersistenceMapper mapper) {
        this.codeRepository = codeRepository;
        this.householdRepository = householdRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public InvitationCode save(InvitationCode invitationCode) {
        codeRepository.findByHouseholdId(invitationCode.householdId()).ifPresent(old -> {
            codeRepository.delete(old);
            codeRepository.flush();
        });
        InvitationCodeEntity entity = new InvitationCodeEntity(
                invitationCode.code(),
                householdRepository.getReferenceById(invitationCode.householdId()),
                invitationCode.createdByUserId(),
                invitationCode.createdAt(),
                invitationCode.expiresAt());
        return mapper.toDomain(codeRepository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvitationCode> findByCode(String code) {
        return codeRepository.findById(code).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvitationCode> findByHouseholdId(UUID householdId) {
        return codeRepository.findByHouseholdId(householdId).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByCode(String code) {
        return codeRepository.existsById(code);
    }

    @Override
    @Transactional
    public void deleteByHouseholdId(UUID householdId) {
        codeRepository.deleteByHouseholdId(householdId);
    }

    @Override
    @Transactional
    public int deleteExpiredBefore(Instant cutoff) {
        return codeRepository.deleteExpiredBefore(cutoff);
    }

    @Override
    @Transactional(readOnly = true)
    public long countActive(Instant now) {
        return codeRepository.countByExpiresAtAfter(now);
    }
}