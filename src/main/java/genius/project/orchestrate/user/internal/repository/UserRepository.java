package genius.project.orchestrate.user.internal.repository;

import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Порт збереження користувачів.
 * <p>{@link #save} оновлює лише профіль (ім'я та email). Хеш пароля змінюється окремо
 * ({@link #updatePassword}), а видалення — це {@link #anonymize}: рядок лишається в БД заради історії.
 */
public interface UserRepository {

    User save(User user);

    User register(User user, String passwordHash);

    Optional<UserCredentials> findCredentialsByEmail(String email);

    Optional<UserCredentials> findCredentialsById(UUID userId);

    Optional<User> findById(UUID userId);

    Optional<User> findByEmail(String email);

    List<User> findAll();

    List<User> findAllById(Collection<UUID> userIds);

    boolean existsById(UUID userId);

    /** Зберігає новий хеш пароля користувача. */
    void updatePassword(UUID userId, String passwordHash);

    /** Записує анонімізовані дані й очищає хеш пароля; позначка {@code deletedAt} береться з домену. */
    User anonymize(User user);
}