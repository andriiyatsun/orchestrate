package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link ScheduledSwapRepository}: відкладені обміни, що застосовуються під час
 * переходу на новий цикл ротації.
 */
@Repository
class JpaScheduledSwapRepository implements ScheduledSwapRepository {

    private final SpringDataScheduledSwapRepository repository;
    private final ChorePersistenceMapper mapper;

    JpaScheduledSwapRepository(SpringDataScheduledSwapRepository repository,
                               ChorePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public ScheduledSwap save(ScheduledSwap swap) {
        return mapper.toDomain(repository.save(mapper.toEntity(swap)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduledSwap> findByChoreIdAndCycleNumber(UUID choreId, int cycleNumber) {
        return repository.findByChoreIdAndCycleNumber(choreId, cycleNumber).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduledSwap> findByChoreIds(Collection<UUID> choreIds) {
        if (choreIds.isEmpty()) {
            return List.of();
        }
        return repository.findByChoreIdIn(choreIds).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void deleteInvolving(UUID choreId, UUID userId) {
        repository.deleteInvolving(choreId, userId);
    }

    @Override
    @Transactional
    public void deleteExpired(UUID choreId, int currentCycleNumber) {
        repository.deleteExpired(choreId, currentCycleNumber);
    }

    @Override
    @Transactional
    public int deleteAllExpired() {
        return repository.deleteAllExpired();
    }
}
