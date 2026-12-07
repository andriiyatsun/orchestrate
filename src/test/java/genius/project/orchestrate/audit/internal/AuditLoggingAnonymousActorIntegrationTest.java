package genius.project.orchestrate.audit.internal;

import genius.project.orchestrate.audit.AuditActorProvider;
import genius.project.orchestrate.audit.AuditLogService;
import genius.project.orchestrate.audit.AuditRecord;
import genius.project.orchestrate.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Перевіряє запис аудиту з реальним {@link AuditActorProvider}, який читає {@code SecurityContext},
 * а не зі стабом: без автентифікації аудит пише {@code user_id = null}, з автентифікацією — ідентифікатор.
 */
@IntegrationTest
class AuditLoggingAnonymousActorIntegrationTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    @Autowired
    private AuditActorProvider actorProvider;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private AuditLoggingAspectTest.Target target;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        AspectJProxyFactory factory = new AspectJProxyFactory(new AuditLoggingAspectTest.Target());
        factory.addAspect(new AuditLoggingAspect(auditLogService, actorProvider));
        target = factory.getProxy();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("без автентифікації аудит пише user_id = null")
    void anonymous_RecordsNullUser() {
        target.work("a", 1);

        assertThat(captured().userId()).isNull();
    }

    @Test
    @DisplayName("з автентифікацією аудит пише ідентифікатор користувача")
    void authenticated_RecordsUserId() {
        var principal = new genius.project.orchestrate.user.UserPrincipal(
                USER_ID, "audit@example.com", "Аудит", passwordEncoder.encode("irrelevant"), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        target.work("a", 1);

        assertThat(captured().userId()).isEqualTo(USER_ID);
    }

    private AuditRecord captured() {
        ArgumentCaptor<AuditRecord> captor = ArgumentCaptor.forClass(AuditRecord.class);
        verify(auditLogService).record(captor.capture());
        return captor.getValue();
    }
}