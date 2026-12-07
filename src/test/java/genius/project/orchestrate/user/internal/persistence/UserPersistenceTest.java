package genius.project.orchestrate.user.internal.persistence;

import genius.project.orchestrate.TestcontainersConfiguration;
import genius.project.orchestrate.user.exception.EmailAlreadyTakenException;
import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;
import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.UserService;
import genius.project.orchestrate.user.dto.UserResponse;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Перевіряє збереження та читання користувачів у PostgreSQL, зокрема роль і облікові дані.
 * <p>Ініціалізатор адміністратора вимкнено: тест не має залежати від змінних оточення
 * ({@code ORCHESTRATE_ADMIN_*}) і від рядка, який вони створюють у спільній базі.
 */
@SpringBootTest(properties = {
        "orchestrate.admin.email=",
        "orchestrate.admin.password="
})
@Transactional
@Import(TestcontainersConfiguration.class)
@Tag("integration")
class UserPersistenceTest {

    private static final Instant T1 = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-02-01T10:00:00Z");

    @Autowired
    private JpaUserRepository adapter;

    @Autowired
    private UserService userService;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("зберігає користувача і читає всі колонки назад")
    void savesAndReadsBack() {
        UUID id = UUID.randomUUID();
        adapter.save(new User(id, "Анна", "anna@example.com", T1));
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findById(id)).contains(new User(id, "Анна", "anna@example.com", T1));
        assertThat(adapter.existsById(id)).isTrue();
        assertThat(adapter.findByEmail("anna@example.com")).map(User::id).contains(id);
    }

    @Test
    @DisplayName("повторне збереження оновлює ім'я, але не дату створення")
    void saveUpdatesExistingRow() {
        UUID id = UUID.randomUUID();
        adapter.save(new User(id, "Анна", "anna@example.com", T1));
        entityManager.flush();
        entityManager.clear();

        adapter.save(new User(id, "Ганна", "anna@example.com", T2));
        entityManager.flush();
        entityManager.clear();

        User reloaded = adapter.findById(id).orElseThrow();
        assertThat(reloaded.displayName()).isEqualTo("Ганна");
        assertThat(reloaded.createdAt()).isEqualTo(T1);
    }

    @Test
    @DisplayName("findAll повертає користувачів у порядку створення (derived query з OrderBy)")
    void findAllOrderedByCreatedAt() {
        UUID newer = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        adapter.save(new User(newer, "Новий", "new@example.com", T2));
        adapter.save(new User(older, "Старий", "old@example.com", T1));
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findAll()).extracting(User::id).containsSubsequence(older, newer);
    }

    @Test
    @DisplayName("БД не дає зберегти два однакові email (uq_users_email)")
    void emailIsUniqueInDatabase() {
        adapter.save(new User(UUID.randomUUID(), "Анна", "same@example.com", T1));
        adapter.save(new User(UUID.randomUUID(), "Інша Анна", "same@example.com", T2));

        assertThatThrownBy(() -> entityManager.flush())
                .isInstanceOf(ConstraintViolationException.class);
    }

    @Test
    @DisplayName("сервіс на реальній БД: email нормалізується, дубль без урахування регістру відхиляється")
    void serviceRejectsDuplicateEmail() {
        UserResponse created = userService.createUser("Анна", "Anna@Example.com", "plain-pass-1");
        entityManager.flush();
        entityManager.clear();

        assertThat(userService.getUser(created.id()).email()).isEqualTo("anna@example.com");
        assertThatThrownBy(() -> userService.createUser("Анна 2", "ANNA@example.com", "plain-pass-2"))
                .isInstanceOf(EmailAlreadyTakenException.class);
    }

    @Test
    @DisplayName("сервіс на реальній БД зберігає Argon2id-хеш, а не відкритий пароль")
    void serviceStoresArgon2Hash() {
        userService.createUser("Анна", "hashed@example.com", "plain-pass-1");
        entityManager.flush();
        entityManager.clear();

        String hash = adapter.findCredentialsByEmail("hashed@example.com").orElseThrow().passwordHash();
        assertThat(hash).startsWith("$argon2id$").doesNotContain("plain-pass-1");
    }

    @Test
    @DisplayName("register зберігає хеш пароля, findCredentialsByEmail повертає його назад")
    void registerStoresPasswordHash() {
        UUID id = UUID.randomUUID();
        adapter.register(new User(id, "Анна", "cred@example.com", T1), "$argon2id$stored-hash");
        entityManager.flush();
        entityManager.clear();

        UserCredentials credentials = adapter.findCredentialsByEmail("cred@example.com").orElseThrow();
        assertThat(credentials.id()).isEqualTo(id);
        assertThat(credentials.passwordHash()).isEqualTo("$argon2id$stored-hash");
        assertThat(credentials.enabled()).isTrue();
    }

    @Test
    @DisplayName("користувач, збережений через save, не має пароля, але активний")
    void saveWithoutPasswordLeavesHashEmpty() {
        adapter.save(new User(UUID.randomUUID(), "Анна", "nopass@example.com", T1));
        entityManager.flush();
        entityManager.clear();

        UserCredentials credentials = adapter.findCredentialsByEmail("nopass@example.com").orElseThrow();
        assertThat(credentials.passwordHash()).isNull();
        assertThat(credentials.enabled()).isTrue();
    }

    @Test
    @DisplayName("save оновлює профіль, але не затирає хеш пароля")
    void saveKeepsPasswordHash() {
        UUID id = UUID.randomUUID();
        adapter.register(new User(id, "Анна", "keep@example.com", T1), "$argon2id$stored-hash");
        entityManager.flush();
        entityManager.clear();

        adapter.save(new User(id, "Ганна", "keep@example.com", T2));
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findCredentialsByEmail("keep@example.com").orElseThrow().passwordHash())
                .isEqualTo("$argon2id$stored-hash");
    }

    @Test
    @DisplayName("findCredentialsByEmail для невідомого email повертає порожній Optional")
    void credentialsForUnknownEmail() {
        assertThat(adapter.findCredentialsByEmail("ghost@example.com")).isEmpty();
    }

    @Test
    @DisplayName("role зберігається в БД і читається назад, дефолт USER")
    void roleIsPersistedAndReadBack() {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        adapter.register(new User(adminId, "Admin", "admin@example.com", T1), "$argon2id$h");
        adapter.register(new User(userId, "User", "user@example.com", T1), "$argon2id$h");
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findCredentialsByEmail("user@example.com").orElseThrow().role())
                .isEqualTo(UserRole.USER);

        entityManager.createNativeQuery("UPDATE users SET role = 'ADMIN' WHERE id = :id")
                .setParameter("id", adminId).executeUpdate();
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findCredentialsByEmail("admin@example.com").orElseThrow().role())
                .isEqualTo(UserRole.ADMIN);
    }
}
