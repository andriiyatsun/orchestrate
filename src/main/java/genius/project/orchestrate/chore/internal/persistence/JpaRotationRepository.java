package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link RotationRepository}.
 * <p>Порядок учасників зберігається впорядкованою колекцією {@code rotation_order}, на яку діє
 * унікальне обмеження {@code uq_rotation_order_user (chore_id, user_id)}. Обмін чергою міняє двох
 * учасників місцями, тому поелементне оновлення позицій тимчасово дало б дубль {@code user_id}
 * і порушило б це обмеження. Через це збереження наявного розкладу замінює екземпляр колекції:
 * Hibernate виконує recreate — спершу DELETE усіх позицій, потім INSERT нового порядку в одному flush.
 * <p>Оскільки розклад перезаписується з доменного об'єкта, версія порівнюється вручну: якщо між
 * читанням і записом розклад уже змінено, кидається {@link ObjectOptimisticLockingFailureException}.
 */
@Repository
class JpaRotationRepository implements RotationRepository {

    private final SpringDataRotationRepository repository;
    private final ChorePersistenceMapper mapper;

    JpaRotationRepository(SpringDataRotationRepository repository, ChorePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public RotationSchedule save(RotationSchedule schedule) {
        RotationScheduleEntity entity = repository.findById(schedule.choreId()).orElse(null);
        if (entity == null) {
            return mapper.toDomain(repository.save(mapper.toEntity(schedule)));
        }

        verifyVersion(schedule, entity);

        entity.setBaseOrder(new ArrayList<>(schedule.baseOrder()));
        entity.setCurrentIndex(schedule.currentIndex());
        entity.setCurrentCycleNumber(schedule.currentCycleNumber());
        entity.setCycleStartedAt(schedule.cycleStartedAt());

        return mapper.toDomain(repository.saveAndFlush(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RotationSchedule> findByChoreId(UUID choreId) {
        return repository.findById(choreId).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RotationSchedule> findAllByChoreIds(Collection<UUID> choreIds) {
        if (choreIds.isEmpty()) {
            return List.of();
        }
        return repository.findAllByChoreIdIn(choreIds).stream()
                .map(mapper::toDomain)
                .toList();
    }

    /**
     * Перевіряє, що прочитана версія збігається з поточною в БД. {@code null} означає новий
     * розклад і перевірки не потребує.
     */
    private static void verifyVersion(RotationSchedule schedule, RotationScheduleEntity entity) {
        Long expected = schedule.version();
        if (expected != null && !expected.equals(entity.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(RotationScheduleEntity.class, schedule.choreId());
        }
    }
}
