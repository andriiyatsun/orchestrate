package genius.project.orchestrate.chore.internal.persistence;

import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link ChoreParticipantRepository}: участь користувача в ротації обов'язку.
 * <p>Складений ключ {@code (chore_id, user_id)} будує мапер, а посилання на обов'язок адаптер бере
 * через {@code getReferenceById}, щоб не читати зайвий рядок.
 */
@Repository
class JpaChoreParticipantRepository implements ChoreParticipantRepository {

    private final SpringDataChoreParticipantRepository participantRepository;
    private final SpringDataChoreRepository choreRepository;
    private final ChorePersistenceMapper mapper;

    JpaChoreParticipantRepository(SpringDataChoreParticipantRepository participantRepository,
                                  SpringDataChoreRepository choreRepository,
                                  ChorePersistenceMapper mapper) {
        this.participantRepository = participantRepository;
        this.choreRepository = choreRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public ChoreParticipant save(ChoreParticipant participant) {
        var choreProxy = choreRepository.getReferenceById(participant.choreId());
        return mapper.toDomain(participantRepository.save(mapper.toEntity(participant, choreProxy)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ChoreParticipant> findByChoreIdAndUserId(UUID choreId, UUID userId) {
        return participantRepository.findById(new ChoreParticipantId(choreId, userId))
                .map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChoreParticipant> findByChoreId(UUID choreId) {
        return participantRepository.findByIdChoreId(choreId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByChoreIdAndUserId(UUID choreId, UUID userId) {
        return participantRepository.existsByIdChoreIdAndIdUserId(choreId, userId);
    }

    @Override
    @Transactional
    public void deleteByChoreIdAndUserId(UUID choreId, UUID userId) {
        participantRepository.deleteByIdChoreIdAndIdUserId(choreId, userId);
    }
}
