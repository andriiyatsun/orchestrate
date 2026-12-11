package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.audit.AuditLogService;
import genius.project.orchestrate.audit.AuditRecord;
import genius.project.orchestrate.user.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/**
 * Пише в журнал аудиту вхід (успішний і невдалий) та відмови в доступі автентифікованим
 * користувачам. Відмови анонімним запитам — це 401, їх не записуємо, щоб не засмічувати журнал.
 */
@Component
class SecurityEventAuditListener {

    static final String LOGIN_SUCCEEDED = "LOGIN_SUCCEEDED";
    static final String LOGIN_FAILED = "LOGIN_FAILED";
    static final String ACCESS_DENIED = "ACCESS_DENIED";

    private final AuditLogService auditLogService;
    private final Clock clock;

    SecurityEventAuditListener(AuditLogService auditLogService, Clock clock) {
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    @EventListener
    void onSuccess(AuthenticationSuccessEvent event) {
        Authentication authentication = event.getAuthentication();
        auditLogService.record(new AuditRecord(
                userIdOf(authentication), LOGIN_SUCCEEDED, sourceOf(authentication), null, null,
                true, null, null, clock.instant(), 0));
    }

    @EventListener
    void onFailure(AbstractAuthenticationFailureEvent event) {
        Authentication authentication = event.getAuthentication();
        auditLogService.record(new AuditRecord(
                null, LOGIN_FAILED, sourceOf(authentication), "username=" + authentication.getName(), null,
                false, event.getException().getClass().getName(), null, clock.instant(), 0));
    }

    @EventListener
    void onDenied(AuthorizationDeniedEvent<?> event) {
        Authentication authentication = event.getAuthentication().get();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return;
        }
        // Невдалий запис журналу потребує типу помилки (обмеження chk_audit_log_outcome).
        auditLogService.record(new AuditRecord(
                userIdOf(authentication), ACCESS_DENIED, targetOf(event.getObject()), null, null,
                false, AuthorizationDeniedException.class.getName(), null, clock.instant(), 0));
    }

    private static UUID userIdOf(Authentication authentication) {
        return authentication.getPrincipal() instanceof UserPrincipal principal ? principal.getId() : null;
    }

    private static String sourceOf(Authentication authentication) {
        return "Authentication." + authentication.getClass().getSimpleName();
    }

    private static String targetOf(Object object) {
        if (object instanceof MethodInvocation invocation) {
            return invocation.getMethod().getDeclaringClass().getSimpleName() + "." + invocation.getMethod().getName();
        }
        if (object instanceof HttpServletRequest request) {
            return request.getMethod() + " " + request.getRequestURI();
        }
        return object == null ? "unknown" : object.getClass().getSimpleName();
    }
}
