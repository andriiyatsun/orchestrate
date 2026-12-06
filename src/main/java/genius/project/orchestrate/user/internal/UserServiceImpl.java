package genius.project.orchestrate.user.internal;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.user.UserAccountSummary;
import genius.project.orchestrate.user.UserDeletionRequested;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.UserService;
import genius.project.orchestrate.user.dto.UserResponse;
import genius.project.orchestrate.user.exception.EmailAlreadyTakenException;
import genius.project.orchestrate.user.exception.InvalidOldPasswordException;
import genius.project.orchestrate.user.exception.UserNotFoundException;
import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;
import genius.project.orchestrate.user.internal.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Реалізація керування обліковими записами.
 * <p>Час створення й анонімізації береться з ін'єктованого {@link Clock}: у тестах це фіксований
 * годинник, тому позначки часу передбачувані.
 * <p>Видалення виконується в одній транзакції: подія {@link UserDeletionRequested} обробляється
 * синхронно (модуль {@code household} прибирає користувача з домів), і лише після цього дані
 * анонімізуються. Виняток у слухачі відкочує видалення повністю.
 */
@Service
class UserServiceImpl implements UserService {

    /** Ім'я, яке бачить історія після видалення користувача. */
    static final String ANONYMIZED_DISPLAY_NAME = "Видалений користувач";

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final UserDtoMapper dtoMapper;

    UserServiceImpl(UserRepository repository,
                           PasswordEncoder passwordEncoder,
                           ApplicationEventPublisher eventPublisher,
                           Clock clock,
                           UserDtoMapper dtoMapper) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.dtoMapper = dtoMapper;
    }

    @Override
    @Transactional
    @AuditAction(action = "REGISTER_USER", logParameters = false)
    public UserResponse createUser(String displayName, String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        if (repository.findByEmail(normalizedEmail).isPresent()) {
            throw new EmailAlreadyTakenException(normalizedEmail);
        }
        User user = new User(UUID.randomUUID(), displayName.trim(), normalizedEmail, clock.instant());
        User saved = repository.register(user, passwordEncoder.encode(rawPassword));
        log.info("User created: userId={}", saved.id());
        return dtoMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse updateUser(UUID userId, String displayName, String email) {
        User existing = getUserOrThrow(userId);
        String normalizedEmail = normalizeEmail(email);
        repository.findByEmail(normalizedEmail)
                .filter(other -> !other.id().equals(userId))
                .ifPresent(other -> {
                    throw new EmailAlreadyTakenException(normalizedEmail);
                });

        User updated = repository.save(new User(
                existing.id(), displayName.trim(), normalizedEmail, existing.createdAt(), existing.deletedAt()));
        log.info("User profile updated: userId={}", userId);
        return dtoMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void changePassword(UUID userId, String oldPassword, String newPassword) {
        getUserOrThrow(userId);
        UserCredentials credentials = repository.findCredentialsById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        if (credentials.passwordHash() == null
                || !passwordEncoder.matches(oldPassword, credentials.passwordHash())) {
            throw new InvalidOldPasswordException(userId);
        }
        repository.updatePassword(userId, passwordEncoder.encode(newPassword));
        log.info("Password changed: userId={}", userId);
    }

    @Override
    @Transactional
    public void deleteUser(UUID userId) {
        User existing = getUserOrThrow(userId);
        // Тут сама подія й прибирання з домів; виняток у слухачі відкочує всю операцію.
        eventPublisher.publishEvent(new UserDeletionRequested(userId));

        Instant now = clock.instant();
        repository.anonymize(new User(
                existing.id(), ANONYMIZED_DISPLAY_NAME, anonymizedEmail(userId), existing.createdAt(), now));
        log.info("User deleted (anonymized): userId={}", userId);
    }

    /** Історія потребує імені навіть після видалення, тому {@code getUser} показує анонімізовані дані. */
    @Override
    public UserResponse getUser(UUID userId) {
        return dtoMapper.toResponse(repository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId)));
    }

    @Override
    public List<UserResponse> listUsers() {
        return repository.findAll().stream()
                .filter(user -> !user.isDeleted())
                .sorted(Comparator.comparing(User::createdAt))
                .map(dtoMapper::toResponse)
                .toList();
    }

    @Override
    public boolean existsById(UUID userId) {
        return repository.existsById(userId);
    }

    @Override
    public Map<UUID, String> displayNamesOf(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return repository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::id, User::displayName));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserPrincipal> findActivePrincipal(UUID userId) {
        return repository.findCredentialsById(userId)
                .filter(credentials -> !credentials.isDeleted() && credentials.enabled())
                .map(credentials -> new UserPrincipal(credentials.id(), credentials.email(),
                        credentials.displayName(), null, true, credentials.role()));
    }

    @Override
    public UserAccountSummary accountOf(UUID userId) {
        User user = getUserOrThrow(userId);
        return new UserAccountSummary(user.id(), user.displayName(), user.email());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserRole> roleOf(UUID userId) {
        return repository.findCredentialsById(userId).map(UserCredentials::role);
    }

    private User getUserOrThrow(UUID userId) {
        User user = repository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
        if (user.isDeleted()) {
            // Видалений користувач поводиться як невідомий.
            throw new UserNotFoundException(userId);
        }
        return user;
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String anonymizedEmail(UUID userId) {
        return "deleted-" + userId + "@deleted.invalid";
    }
}