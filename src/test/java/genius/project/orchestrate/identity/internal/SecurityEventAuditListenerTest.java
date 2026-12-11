package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.audit.AuditLogService;
import genius.project.orchestrate.audit.AuditRecord;
import genius.project.orchestrate.user.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SecurityEventAuditListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final SecurityEventAuditListener listener =
            new SecurityEventAuditListener(auditLogService, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("успішний вхід записується з ідентифікатором користувача")
    void success_RecordsUser() {
        listener.onSuccess(new AuthenticationSuccessEvent(authenticated()));

        AuditRecord entry = recorded();
        assertThat(entry.action()).isEqualTo(SecurityEventAuditListener.LOGIN_SUCCEEDED);
        assertThat(entry.userId()).isEqualTo(USER_ID);
        assertThat(entry.success()).isTrue();
        assertThat(entry.occurredAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("невдалий вхід записується з логіном і типом помилки, без пароля")
    void failure_RecordsUsernameWithoutPassword() {
        Authentication attempt = UsernamePasswordAuthenticationToken.unauthenticated("eve@example.com", "s3cret!");

        listener.onFailure(new AuthenticationFailureBadCredentialsEvent(attempt, new BadCredentialsException("bad")));

        AuditRecord entry = recorded();
        assertThat(entry.action()).isEqualTo(SecurityEventAuditListener.LOGIN_FAILED);
        assertThat(entry.success()).isFalse();
        assertThat(entry.arguments()).isEqualTo("username=eve@example.com");
        assertThat(entry.errorType()).isEqualTo(BadCredentialsException.class.getName());
        assertThat(entry.toString()).doesNotContain("s3cret!");
    }

    @Test
    @DisplayName("відмова автентифікованому користувачу записується з адресою запиту")
    void denied_Authenticated_Recorded() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users");

        listener.onDenied(new AuthorizationDeniedEvent<>(this::authenticated, request, new AuthorizationDecision(false)));

        AuditRecord entry = recorded();
        assertThat(entry.action()).isEqualTo(SecurityEventAuditListener.ACCESS_DENIED);
        assertThat(entry.userId()).isEqualTo(USER_ID);
        assertThat(entry.methodName()).isEqualTo("GET /api/v1/users");
        assertThat(entry.success()).isFalse();
        assertThat(entry.errorType()).isEqualTo(AuthorizationDeniedException.class.getName());
    }

    @Test
    @DisplayName("відмова анонімному запиту не записується")
    void denied_Anonymous_NotRecorded() {
        Authentication anonymous = new AnonymousAuthenticationToken("key", "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

        listener.onDenied(new AuthorizationDeniedEvent<>(() -> anonymous,
                new MockHttpServletRequest("GET", "/api/v1/users"), new AuthorizationDecision(false)));

        verifyNoInteractions(auditLogService);
    }

    private Authentication authenticated() {
        UserPrincipal principal = new UserPrincipal(USER_ID, "alice@example.com", "Alice", null, true);
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
    }

    private AuditRecord recorded() {
        ArgumentCaptor<AuditRecord> captor = ArgumentCaptor.forClass(AuditRecord.class);
        verify(auditLogService).record(captor.capture());
        return captor.getValue();
    }
}
