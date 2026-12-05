package genius.project.orchestrate.swap.internal.persistence;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link SwapRequestRepository}.
 * <p>Створення вставляє сутність з ідентифікатором і версією з доменного об'єкта, оновлення змінює
 * лише умови та статус керованої сутності — версію на цьому шляху контролює Hibernate.
 */
@Repository
class JpaSwapRequestRepository implements SwapRequestRepository {

    private final SpringDataSwapRequestRepository repository;
    private final SwapRequestPersistenceMapper mapper;

    JpaSwapRequestRepository(SpringDataSwapRequestRepository repository, SwapRequestPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public SwapRequest save(SwapRequest swapRequest) {
        return mapper.toDomain(repository.save(mapper.toEntity(swapRequest)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SwapRequest> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SwapRequest> findByChoreId(UUID choreId) {
        return repository.findByChoreIdOrderByCreatedAtDesc(choreId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SwapRequest> findByChoreIdAndStatus(UUID choreId, SwapRequestStatus status) {
        return repository.findByChoreIdAndStatusOrdered(choreId, status).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsPending(UUID choreId, UUID firstUserId, UUID secondUserId,
                                 SwapType swapType, Integer cycleNumber) {
        if (cycleNumber == null) {
            return repository.existsPendingWithoutCycle(choreId, firstUserId, secondUserId, swapType);
        }
        return repository.existsPendingForCycle(choreId, firstUserId, secondUserId, swapType, cycleNumber);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SwapRequest> findPendingInvolving(UUID userId) {
        return repository.findPendingInvolving(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public SwapRequest update(SwapRequest swapRequest) {
        SwapRequestEntity entity = repository.findById(swapRequest.id())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SWAP_REQUEST_NOT_FOUND", "Swap request not found: " + swapRequest.id()));
        mapper.applyMutableTerms(swapRequest, entity);
        return mapper.toDomain(entity);
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        repository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public long countByStatus(UUID choreId, SwapRequestStatus status) {
        return repository.countByChoreIdAndStatus(choreId, status);
    }

    @Override
    @Transactional(readOnly = true)
    public long countAllByStatus(SwapRequestStatus status) {
        return repository.countByStatus(status);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<SwapRequestStatus, Long> countGroupedByStatus(UUID choreId) {
        Map<SwapRequestStatus, Long> counts = new EnumMap<>(SwapRequestStatus.class);
        for (SwapRequestStatus status : SwapRequestStatus.values()) {
            counts.put(status, 0L);
        }
        repository.countByStatusNative(choreId)
                .forEach(row -> counts.put(SwapRequestStatus.valueOf(row.getStatus()), row.getTotal()));
        return counts;
    }
}
