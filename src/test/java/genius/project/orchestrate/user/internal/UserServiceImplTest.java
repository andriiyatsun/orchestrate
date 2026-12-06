package genius.project.orchestrate.user.internal;

import genius.project.orchestrate.user.UserAccountSummary;
import genius.project.orchestrate.user.dto.UserResponse;
import genius.project.orchestrate.user.internal.repository.UserRepository;

import genius.project.orchestrate.user.exception.EmailAlreadyTakenException;
import genius.project.orchestrate.user.exception.UserNotFoundException;
import genius.project.orchestrate.user.UserDeletionRequested;
import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.exception.InvalidOldPasswordException;
import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository repository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private Clock clock;

    private final UserDtoMapper dtoMapper = org.mapstruct.factory.Mappers.getMapper(UserDtoMapper.class);

    private UserServiceImpl service;

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(NOW);
        service = new UserServiceImpl(repository, passwordEncoder, eventPublisher, clock, dtoMapper);
    }

    @Nested
    @DisplayName("createUser")
    class CreateUser {

        @Test
        @DisplayName("зберігає користувача з нормалізованим email та обрізаним іменем")
        void savesNormalizedUser() {
            when(repository.findByEmail("anna@example.com")).thenReturn(Optional.empty());
            when(passwordEncoder.encode("plain-pass-1")).thenReturn("$argon2id$hash");
            when(repository.register(any(), any())).thenAnswer(inv -> inv.getArgument(0));

            UserResponse created = service.createUser("  Анна  ", "  Anna@Example.COM ", "plain-pass-1");

            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(repository).register(captor.capture(), eq("$argon2id$hash"));
            assertThat(captor.getValue().displayName()).isEqualTo("Анна");
            assertThat(captor.getValue().email()).isEqualTo("anna@example.com");
            assertThat(captor.getValue().id()).isNotNull();
            assertThat(captor.getValue().createdAt()).isNotNull();
            assertThat(created.id()).isEqualTo(captor.getValue().id());
            assertThat(created.displayName()).isEqualTo("Анна");
            assertThat(created.email()).isEqualTo("anna@example.com");
        }

        @Test
        @DisplayName("у сховище йде лише хеш: відкритий пароль не зберігається")
        void storesHashNotRawPassword() {
            when(repository.findByEmail("anna@example.com")).thenReturn(Optional.empty());
            when(passwordEncoder.encode("plain-pass-1")).thenReturn("$argon2id$hash");
            when(repository.register(any(), any())).thenAnswer(inv -> inv.getArgument(0));

            service.createUser("Анна", "anna@example.com", "plain-pass-1");

            verify(repository).register(any(), eq("$argon2id$hash"));
            verify(repository, never()).register(any(), eq("plain-pass-1"));
        }

        @Test
        @DisplayName("зайнятий email (без урахування регістру) — EmailAlreadyTakenException, нічого не зберігається")
        void duplicateEmail_Throws() {
            when(repository.findByEmail("anna@example.com"))
                    .thenReturn(Optional.of(user(USER_ID, "anna@example.com")));

            assertThatThrownBy(() -> service.createUser("Анна", "ANNA@example.com", "plain-pass-1"))
                    .isInstanceOf(EmailAlreadyTakenException.class)
                    .extracting("errorCode").isEqualTo("EMAIL_ALREADY_TAKEN");
            verify(repository, never()).register(any(), any());
            verify(passwordEncoder, never()).encode(any());
        }
    }

    @Nested
    @DisplayName("getUser / listUsers / existsById")
    class Queries {

        @Test
        @DisplayName("getUser повертає знайденого користувача")
        void getUser_Found() {
            User stored = user(USER_ID, "a@b.c");
            when(repository.findById(USER_ID)).thenReturn(Optional.of(stored));

            assertThat(service.getUser(USER_ID))
                    .isEqualTo(new UserResponse(stored.id(), stored.displayName(), stored.email(),
                            stored.createdAt()));
        }

        @Test
        @DisplayName("getUser для неіснуючого — UserNotFoundException")
        void getUser_NotFound() {
            when(repository.findById(USER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getUser(USER_ID))
                    .isInstanceOf(UserNotFoundException.class)
                    .extracting("errorCode").isEqualTo("USER_NOT_FOUND");
        }

        @Test
        @DisplayName("listUsers сортує за датою створення")
        void listUsers_SortedByCreatedAt() {
            User older = new User(UUID.randomUUID(), "old", "o@x.y", Instant.parse("2026-01-01T00:00:00Z"));
            User newer = new User(UUID.randomUUID(), "new", "n@x.y", Instant.parse("2026-02-01T00:00:00Z"));
            when(repository.findAll()).thenReturn(List.of(newer, older));

            assertThat(service.listUsers()).extracting(UserResponse::id).containsExactly(older.id(), newer.id());
        }

        @Test
        @DisplayName("accountOf повертає ім'я та email активного користувача")
        void accountOf_Active() {
            when(repository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID, "a@b.c")));

            assertThat(service.accountOf(USER_ID)).isEqualTo(new UserAccountSummary(USER_ID, "Анна", "a@b.c"));
        }

        @Test
        @DisplayName("accountOf для видаленого — USER_NOT_FOUND")
        void accountOf_Deleted() {
            when(repository.findById(USER_ID)).thenReturn(Optional.of(
                    new User(USER_ID, "Видалений користувач", "deleted-x@deleted.invalid", NOW, NOW)));

            assertThatThrownBy(() -> service.accountOf(USER_ID)).isInstanceOf(UserNotFoundException.class);
        }

        @Test
        @DisplayName("existsById делегує репозиторію")
        void existsById_Delegates() {
            when(repository.existsById(USER_ID)).thenReturn(true);

            assertThat(service.existsById(USER_ID)).isTrue();
        }
    }

    private static User user(UUID id, String email) {
        return new User(id, "Анна", email, Instant.now());
    }
    @Nested
    @DisplayName("updateUser")
    class UpdateUser {

        @Test
        @DisplayName("нормалізує email, обрізає ім'я і зберігає профіль")
        void updatesProfile() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findByEmail("new@example.com")).thenReturn(Optional.empty());
            when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            UserResponse updated = service.updateUser(USER_ID, "  Ганна  ", "  New@Example.COM ");

            assertThat(updated.displayName()).isEqualTo("Ганна");
            assertThat(updated.email()).isEqualTo("new@example.com");
            assertThat(updated.createdAt()).isEqualTo(NOW);
            assertThat(updated.createdAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("email іншого користувача — EMAIL_ALREADY_TAKEN")
        void duplicateEmail() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findByEmail("taken@example.com"))
                    .thenReturn(Optional.of(new User(UUID.randomUUID(), "Інший", "taken@example.com", NOW)));

            assertThatThrownBy(() -> service.updateUser(USER_ID, "Анна", "taken@example.com"))
                    .isInstanceOf(EmailAlreadyTakenException.class)
                    .extracting("errorCode").isEqualTo("EMAIL_ALREADY_TAKEN");

            verify(repository, never()).save(any());
        }

        @Test
        @DisplayName("власний email не вважається зайнятим")
        void ownEmailAllowed() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findByEmail("anna@example.com"))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            assertThat(service.updateUser(USER_ID, "Анна", "anna@example.com").email())
                    .isEqualTo("anna@example.com");
        }

        @Test
        @DisplayName("видалений користувач — USER_NOT_FOUND")
        void deletedUser() {
            when(repository.findById(USER_ID)).thenReturn(Optional.of(
                    new User(USER_ID, "Видалений користувач", "deleted-x@deleted.invalid", NOW, NOW)));

            assertThatThrownBy(() -> service.updateUser(USER_ID, "Анна", "anna@example.com"))
                    .isInstanceOf(UserNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("changePassword")
    class ChangePassword {

        @Test
        @DisplayName("правильний старий пароль: новий хеш збережено")
        void changesPassword() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findCredentialsById(USER_ID)).thenReturn(Optional.of(
                    new UserCredentials(USER_ID, "anna@example.com", "Анна", "$argon2id$old", true)));
            when(passwordEncoder.matches("old-pass", "$argon2id$old")).thenReturn(true);
            when(passwordEncoder.encode("new-pass")).thenReturn("$argon2id$new");

            service.changePassword(USER_ID, "old-pass", "new-pass");

            verify(repository).updatePassword(USER_ID, "$argon2id$new");
        }

        @Test
        @DisplayName("невірний старий пароль — INVALID_OLD_PASSWORD")
        void wrongOldPassword() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findCredentialsById(USER_ID)).thenReturn(Optional.of(
                    new UserCredentials(USER_ID, "anna@example.com", "Анна", "$argon2id$old", true)));
            when(passwordEncoder.matches("bad", "$argon2id$old")).thenReturn(false);

            assertThatThrownBy(() -> service.changePassword(USER_ID, "bad", "new-pass"))
                    .isInstanceOf(InvalidOldPasswordException.class)
                    .extracting("errorCode").isEqualTo("INVALID_OLD_PASSWORD");

            verify(repository, never()).updatePassword(any(), any());
        }

        @Test
        @DisplayName("очищений хеш (анонімізований) — INVALID_OLD_PASSWORD")
        void clearedHash() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.findCredentialsById(USER_ID)).thenReturn(Optional.of(
                    new UserCredentials(USER_ID, "anna@example.com", "Анна", null, true)));

            assertThatThrownBy(() -> service.changePassword(USER_ID, "any", "new-pass"))
                    .isInstanceOf(InvalidOldPasswordException.class);
        }
    }

    @Nested
    @DisplayName("deleteUser")
    class DeleteUser {

        @Test
        @DisplayName("публікує подію і анонімізує дані з часом годинника")
        void anonymizes() {
            when(repository.findById(USER_ID))
                    .thenReturn(Optional.of(new User(USER_ID, "Анна", "anna@example.com", NOW)));
            when(repository.anonymize(any())).thenAnswer(inv -> inv.getArgument(0));

            service.deleteUser(USER_ID);

            verify(eventPublisher).publishEvent(new UserDeletionRequested(USER_ID));
            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(repository).anonymize(captor.capture());
            assertThat(captor.getValue().displayName()).isEqualTo("Видалений користувач");
            assertThat(captor.getValue().email()).isEqualTo("deleted-" + USER_ID + "@deleted.invalid");
            assertThat(captor.getValue().deletedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("повторне видалення — USER_NOT_FOUND, подія не публікується")
        void alreadyDeleted() {
            when(repository.findById(USER_ID)).thenReturn(Optional.of(
                    new User(USER_ID, "Видалений користувач", "deleted-x@deleted.invalid", NOW, NOW)));

            assertThatThrownBy(() -> service.deleteUser(USER_ID))
                    .isInstanceOf(UserNotFoundException.class);

            verify(eventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    @DisplayName("listUsers")
    class ListUsers {

        @Test
        @DisplayName("виключає видалених, сортує за часом створення")
        void excludesDeleted() {
            User older = new User(UUID.randomUUID(), "old", "o@x.y", Instant.parse("2026-01-01T00:00:00Z"));
            User newer = new User(UUID.randomUUID(), "new", "n@x.y", Instant.parse("2026-02-01T00:00:00Z"));
            User deleted = new User(UUID.randomUUID(), "gone", "g@x.y", Instant.parse("2025-12-01T00:00:00Z"), NOW);
            when(repository.findAll()).thenReturn(List.of(newer, deleted, older));

            assertThat(service.listUsers()).extracting(UserResponse::id).containsExactly(older.id(), newer.id());
        }
    }

    @Nested
    @DisplayName("roleOf")
    class RoleOf {

        @Test
        @DisplayName("повертає роль із облікових даних користувача")
        void returnsStoredRole() {
            when(repository.findCredentialsById(USER_ID)).thenReturn(Optional.of(
                    new UserCredentials(USER_ID, "anna@example.com", "Анна", "$argon2id$x", true, UserRole.ADMIN)));

            assertThat(service.roleOf(USER_ID)).contains(UserRole.ADMIN);
        }

        @Test
        @DisplayName("невідомий користувач — порожній результат")
        void unknownUser_Empty() {
            when(repository.findCredentialsById(USER_ID)).thenReturn(Optional.empty());

            assertThat(service.roleOf(USER_ID)).isEmpty();
        }
    }
}
