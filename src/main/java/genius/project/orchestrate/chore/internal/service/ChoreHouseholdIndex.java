package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
class ChoreHouseholdIndex {

    static final String CACHE = "chore-households";

    private final ChoreRepository choreRepository;

    ChoreHouseholdIndex(ChoreRepository choreRepository) {
        this.choreRepository = choreRepository;
    }

    @Cacheable(cacheNames = CACHE, unless = "#result == null")
    public Optional<UUID> householdIdOf(UUID choreId) {
        return choreRepository.findById(choreId).map(Chore::householdId);
    }

    @CacheEvict(cacheNames = CACHE)
    public void forget(UUID choreId) {
        // Тіло навмисно порожнє: анотація прибирає запис із кешу, іншої роботи метод не виконує.
    }
}
