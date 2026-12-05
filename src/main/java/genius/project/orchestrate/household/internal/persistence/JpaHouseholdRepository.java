package genius.project.orchestrate.household.internal.persistence;

import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.repository.HouseholdRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link HouseholdRepository}.
 * <p>Оновлення змінює лише назву й власника керованої сутності; дата створення не перезаписується.
 */
@Repository
class JpaHouseholdRepository implements HouseholdRepository {

    private final SpringDataHouseholdRepository repository;
    private final HouseholdPersistenceMapper mapper;

    JpaHouseholdRepository(SpringDataHouseholdRepository repository, HouseholdPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public Household save(Household household) {
        HouseholdEntity entity = repository.findById(household.id())
                .map(existing -> {
                    existing.setName(household.name());
                    existing.setOwnerId(household.ownerId());
                    return existing;
                })
                .orElseGet(() -> new HouseholdEntity(
                        household.id(), household.name(), household.ownerId(), household.createdAt()));
        return mapper.toDomain(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Household> findById(UUID householdId) {
        return repository.findById(householdId).map(mapper::toDomain);
    }

    /** Членства й права зникають разом із домом через каскад, код запрошення — через ON DELETE CASCADE. */
    @Override
    @Transactional
    public void deleteById(UUID householdId) {
        repository.findById(householdId).ifPresent(repository::delete);
    }
}