package genius.project.orchestrate.user.internal.persistence;

import genius.project.orchestrate.user.exception.UserNotFoundException;
import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;
import genius.project.orchestrate.user.internal.repository.UserRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-адаптер порту {@link UserRepository}.
 * <p>Профіль і облікові дані перетворює {@link UserPersistenceMapper}. Оновлення профілю не затирає
 * хеш пароля, роль і прапорець блокування: вони змінюються лише окремими сценаріями.
 */
@Repository
class JpaUserRepository implements UserRepository {

    private final SpringDataUserRepository repository;
    private final UserPersistenceMapper mapper;

    JpaUserRepository(SpringDataUserRepository repository, UserPersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public User save(User user) {
        UserEntity entity = repository.findById(user.id())
                .map(existing -> {
                    existing.setDisplayName(user.displayName());
                    existing.setEmail(user.email());
                    return existing;
                })
                .orElseGet(() -> mapper.toEntity(user));
        return mapper.toDomain(repository.save(entity));
    }

    @Override
    @Transactional
    public User register(User user, String passwordHash) {
        UserEntity entity = new UserEntity(
                user.id(), user.displayName(), user.email(), user.createdAt(), passwordHash);
        return mapper.toDomain(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserCredentials> findCredentialsByEmail(String email) {
        return repository.findByEmail(email).map(mapper::toCredentials);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserCredentials> findCredentialsById(UUID userId) {
        return repository.findById(userId).map(mapper::toCredentials);
    }

    @Override
    @Transactional
    public void updatePassword(UUID userId, String passwordHash) {
        UserEntity entity = repository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        entity.setPasswordHash(passwordHash);
        repository.save(entity);
    }

    @Override
    @Transactional
    public User anonymize(User user) {
        UserEntity entity = repository.findById(user.id())
                .orElseThrow(() -> new UserNotFoundException(user.id()));
        entity.setDisplayName(user.displayName());
        entity.setEmail(user.email());
        entity.setPasswordHash(null);
        entity.setDeletedAt(user.deletedAt());
        return mapper.toDomain(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findById(UUID userId) {
        return repository.findById(userId).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return repository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<User> findAll() {
        return repository.findAllByOrderByCreatedAtAsc().stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<User> findAllById(Collection<UUID> userIds) {
        return repository.findAllById(userIds).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(UUID userId) {
        return repository.existsById(userId);
    }
}