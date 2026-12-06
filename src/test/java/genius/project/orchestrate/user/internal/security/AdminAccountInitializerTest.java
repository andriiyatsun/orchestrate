package genius.project.orchestrate.user.internal.security;

import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.internal.persistence.SpringDataUserRepository;
import genius.project.orchestrate.user.internal.persistence.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminAccountInitializerTest {

    private static final String EMAIL = "admin@orchestrate.test";
    private static final String PASSWORD = "admin-password-123";

    @Mock
    private SpringDataUserRepository repository;

    private final PasswordEncoder passwordEncoder = new PrefixPasswordEncoder();

    private AdminAccountInitializer initializer(String email, String password) {
        return new AdminAccountInitializer(repository, passwordEncoder, email, password);
    }

    @Test
    @DisplayName("обидві змінні порожні: адміністратор не створюється")
    void bothBlank_doesNothing() {
        initializer("", "").initialize();

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("задано лише email: застосунок не стартує")
    void onlyEmail_fails() {
        assertThatThrownBy(() -> initializer(EMAIL, "").initialize())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("together");
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("задано лише пароль: застосунок не стартує")
    void onlyPassword_fails() {
        assertThatThrownBy(() -> initializer("", PASSWORD).initialize())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("together");
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("пароль коротший за 12 символів: застосунок не стартує")
    void shortPassword_fails() {
        assertThatThrownBy(() -> initializer(EMAIL, "short-pass1").initialize())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("between 12 and 128");
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("пароль довший за 128 символів: застосунок не стартує")
    void tooLongPassword_fails() {
        assertThatThrownBy(() -> initializer(EMAIL, "a".repeat(129)).initialize())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("between 12 and 128");
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("пароль рівно з 12 символів приймається")
    void passwordOfMinimumLength_isAccepted() {
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        initializer(EMAIL, "twelve-chars").initialize();

        verify(repository).save(any(UserEntity.class));
    }

    @Test
    @DisplayName("користувача немає: створюється адміністратор із хешем пароля, email нормалізується")
    void missingUser_isCreatedAsAdmin() {
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        initializer("  Admin@Orchestrate.Test ", PASSWORD).initialize();

        ArgumentCaptor<UserEntity> saved = ArgumentCaptor.forClass(UserEntity.class);
        verify(repository).save(saved.capture());
        UserEntity admin = saved.getValue();
        assertThat(admin.getEmail()).isEqualTo(EMAIL);
        assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(admin.getDisplayName()).isEqualTo(AdminAccountInitializer.DISPLAY_NAME);
        assertThat(admin.getPasswordHash()).isEqualTo("hash:" + PASSWORD);
        assertThat(admin.getId()).isNotNull();
        assertThat(admin.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("звичайний користувач підвищується до ADMIN, пароль приводиться до заданого")
    void existingUser_isPromotedAndPasswordReset() {
        UserEntity existing = new UserEntity(UUID.randomUUID(), "Anna", EMAIL, Instant.now(), "hash:old-password-123");
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        initializer(EMAIL, PASSWORD).initialize();

        verify(repository).save(existing);
        assertThat(existing.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(existing.getPasswordHash()).isEqualTo("hash:" + PASSWORD);
        assertThat(existing.getDisplayName()).isEqualTo("Anna");
    }

    @Test
    @DisplayName("користувач без пароля отримує заданий пароль")
    void existingUserWithoutPassword_getsPassword() {
        UserEntity existing = new UserEntity(UUID.randomUUID(), "Anna", EMAIL, Instant.now());
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        initializer(EMAIL, PASSWORD).initialize();

        verify(repository).save(existing);
        assertThat(existing.getPasswordHash()).isEqualTo("hash:" + PASSWORD);
    }

    @Test
    @DisplayName("адміністратор уже налаштований: повторний запуск нічого не змінює")
    void upToDateAdmin_isNotSavedAgain() {
        UserEntity existing = new UserEntity(UUID.randomUUID(), "Boss", EMAIL, Instant.now(),
                "hash:" + PASSWORD, UserRole.ADMIN);
        when(repository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        initializer(EMAIL, PASSWORD).initialize();

        verify(repository, never()).save(any(UserEntity.class));
    }

    private static final class PrefixPasswordEncoder implements PasswordEncoder {

        @Override
        public String encode(CharSequence rawPassword) {
            return "hash:" + rawPassword;
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            return encode(rawPassword).equals(encodedPassword);
        }
    }
}
