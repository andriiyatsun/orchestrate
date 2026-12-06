package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.common.exception.UnauthorizedException;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TOKEN_ID = UUID.randomUUID();

    @Mock
    private RefreshTokenStore store;

    @Mock
    private UserClient userClient;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(store, userClient, Clock.fixed(NOW, ZoneOffset.UTC), 14);
    }

    @Test
    @DisplayName("видача зберігає лише SHA-256 токена і строк дії 14 днів")
    void issue_StoresHashOnly() {
        String token = service.issue(USER_ID);

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(store).insert(any(UUID.class), eq(USER_ID), hash.capture(), eq(NOW), eq(NOW.plus(Duration.ofDays(14))));
        assertThat(hash.getValue()).isEqualTo(RefreshTokenService.hash(token)).isNotEqualTo(token).hasSize(64);
        assertThat(token).hasSizeGreaterThanOrEqualTo(43);
    }

    @Test
    @DisplayName("ротація відкликає пред'явлений токен і видає новий для активного користувача")
    void rotate_RevokesPresentedAndIssuesNew() {
        UserPrincipal principal = new UserPrincipal(USER_ID, "alice@example.com", "Alice", null, true);
        when(store.findForUpdate(RefreshTokenService.hash("old")))
                .thenReturn(Optional.of(stored(NOW.plus(Duration.ofDays(1)), null)));
        when(userClient.findActivePrincipal(USER_ID)).thenReturn(Optional.of(principal));

        RefreshTokenService.Rotation rotation = service.rotate("old");

        verify(store).revoke(TOKEN_ID, NOW);
        assertThat(rotation.principal()).isEqualTo(principal);
        assertThat(rotation.refreshToken()).isNotEqualTo("old");
        verify(store).insert(any(UUID.class), eq(USER_ID), eq(RefreshTokenService.hash(rotation.refreshToken())),
                eq(NOW), any(Instant.class));
    }

    @Test
    @DisplayName("повторне пред'явлення відкликаного токена відкликає всі токени користувача")
    void rotate_ReusedToken_RevokesAll() {
        when(store.findForUpdate(RefreshTokenService.hash("reused")))
                .thenReturn(Optional.of(stored(NOW.plus(Duration.ofDays(1)), NOW.minusSeconds(30))));

        assertThatThrownBy(() -> service.rotate("reused"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("errorCode").isEqualTo(RefreshTokenService.INVALID_REFRESH_TOKEN);
        verify(store).revokeAllOf(USER_ID, NOW);
        verify(store, never()).insert(any(), any(), anyString(), any(), any());
    }

    @Test
    @DisplayName("прострочений або невідомий токен не приймається")
    void rotate_ExpiredOrUnknown_Rejected() {
        when(store.findForUpdate(RefreshTokenService.hash("expired")))
                .thenReturn(Optional.of(stored(NOW, null)));
        when(store.findForUpdate(RefreshTokenService.hash("unknown"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("expired")).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.rotate("unknown")).isInstanceOf(UnauthorizedException.class);
        verify(store, never()).insert(any(), any(), anyString(), any(), any());
    }

    @Test
    @DisplayName("видалений або вимкнений користувач не отримує нових токенів")
    void rotate_InactiveUser_Rejected() {
        when(store.findForUpdate(RefreshTokenService.hash("orphan")))
                .thenReturn(Optional.of(stored(NOW.plus(Duration.ofDays(1)), null)));
        when(userClient.findActivePrincipal(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("orphan")).isInstanceOf(UnauthorizedException.class);
        verify(store).revoke(TOKEN_ID, NOW);
        verify(store, never()).insert(any(), any(), anyString(), any(), any());
    }

    @Test
    @DisplayName("вихід відкликає токен; невідомий токен ігнорується")
    void revoke_IsIdempotent() {
        when(store.findForUpdate(RefreshTokenService.hash("known")))
                .thenReturn(Optional.of(stored(NOW.plus(Duration.ofDays(1)), null)));
        when(store.findForUpdate(RefreshTokenService.hash("unknown"))).thenReturn(Optional.empty());

        service.revoke("known");
        service.revoke("unknown");

        verify(store).revoke(TOKEN_ID, NOW);
    }

    private static RefreshTokenStore.StoredRefreshToken stored(Instant expiresAt, Instant revokedAt) {
        return new RefreshTokenStore.StoredRefreshToken(TOKEN_ID, USER_ID, expiresAt, revokedAt);
    }
}
