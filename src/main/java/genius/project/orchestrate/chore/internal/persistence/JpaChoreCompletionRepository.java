package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link ChoreCompletionRepository}.
 * <p>Будує сутність із доменного об'єкта, тому {@code version} переноситься назад у БД: {@code null}
 * означає новий запис, а розбіжність версій дає {@code OptimisticLockingFailureException}.
 * Кожен метод виконується у власній транзакції: читання — лише для читання, записи — читання-запис.
 */
@Repository
class JpaChoreCompletionRepository implements ChoreCompletionRepository {

    private final SpringDataChoreCompletionRepository completionRepository;
    private final SpringDataChoreRepository choreRepository;
    private final ChorePersistenceMapper mapper;

    JpaChoreCompletionRepository(SpringDataChoreCompletionRepository completionRepository,
                                 SpringDataChoreRepository choreRepository,
                                 ChorePersistenceMapper mapper) {
        this.completionRepository = completionRepository;
        this.choreRepository = choreRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OverdueCompletion> findPendingCompletedBefore(Instant cutoff) {
        return completionRepository.findOverdue(ConfirmationStatus.PENDING, cutoff).stream()
                .map(row -> new OverdueCompletion(row.getHouseholdId(), row.getUserId(), row.getCompletedAt()))
                .toList();
    }

    @Override
    @Transactional
    public ChoreCompletion save(ChoreCompletion completion) {
        var choreProxy = choreRepository.getReferenceById(completion.choreId());
        var entity = mapper.toEntity(completion, choreProxy);
        return mapper.toDomain(completionRepository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ChoreCompletion> findById(UUID completionId) {
        return completionRepository.findById(completionId).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChoreCompletion> findByChoreId(UUID choreId) {
        return completionRepository.findByChoreId(choreId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChoreCompletion> findPendingByChoreIds(Collection<UUID> choreIds) {
        if (choreIds.isEmpty()) {
            return List.of();
        }
        return completionRepository.findByChoreIdInAndStatus(choreIds, ConfirmationStatus.PENDING).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsActiveForCycle(UUID choreId, int cycleNumber) {
        return completionRepository.existsByChoreIdAndCycleNumberAndStatusNot(
                choreId, cycleNumber, ConfirmationStatus.REJECTED);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsPendingForCycle(UUID choreId, int cycleNumber) {
        return completionRepository.existsByChoreIdAndCycleNumberAndStatus(
                choreId, cycleNumber, ConfirmationStatus.PENDING);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompletionCount> countByHouseholdAndPeriod(UUID householdId, Instant from, Instant to) {
        return completionRepository.countByHouseholdAndPeriod(householdId, from, to,
                        List.of(ConfirmationStatus.CONFIRMED, ConfirmationStatus.NOT_REQUIRED))
                .stream()
                .map(row -> new CompletionCount(row.getUserId(), row.getChoreId(), row.getTotal()))
                .toList();
    }

    @Override
    @Transactional
    public void deleteById(UUID completionId) {
        completionRepository.deleteById(completionId);
    }
}
