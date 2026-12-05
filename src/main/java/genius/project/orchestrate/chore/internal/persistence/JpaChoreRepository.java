package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link ChoreRepository}.
 * <p>Оновлення змінює керовану сутність (ідентифікатор і дата створення не перезаписуються),
 * новий обов'язок створюється з доменного об'єкта. Колекції учасників і виконань обслуговуються
 * каскадом, тому мапер їх не торкається.
 */
@Repository
class JpaChoreRepository implements ChoreRepository {

    private final SpringDataChoreRepository repository;
    private final ChorePersistenceMapper mapper;

    JpaChoreRepository(SpringDataChoreRepository repository, ChorePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public Chore save(Chore chore) {
        ChoreEntity entity = repository.findById(chore.id())
                .map(existing -> {
                    mapper.copyScalarsInto(chore, existing);
                    return existing;
                })
                .orElseGet(() -> mapper.toEntity(chore));
        return mapper.toDomain(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Chore> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Chore> findAll() {
        return repository.findAll().stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChoreWithParticipants> findAllWithParticipants(UUID householdId) {
        List<ChoreEntity> entities = householdId == null
                ? repository.findAllWithParticipants()
                : repository.findAllByHouseholdIdWithParticipants(householdId);
        return entities.stream()
                .map(mapper::toDomainWithParticipants)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ChoreWithParticipants> findByIdWithParticipants(UUID id) {
        return repository.findByIdWithParticipants(id).map(mapper::toDomainWithParticipants);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Chore> findAllByHouseholdId(UUID householdId) {
        return repository.findAllByHouseholdId(householdId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findChoreIdsByHouseholdIdAndParticipant(UUID householdId, UUID userId) {
        return repository.findChoreIdsByHouseholdIdAndParticipant(householdId, userId);
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        repository.deleteById(id);
    }
}
