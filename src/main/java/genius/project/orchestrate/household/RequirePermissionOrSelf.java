package genius.project.orchestrate.household;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("@householdAccess.isMember(authentication, #householdId) and (@householdAccess.isSelf(authentication, #userId) "
        + "or @householdAccess.hasPermission(authentication, #householdId, '{value}'))")
public @interface RequirePermissionOrSelf {

    MembershipPermission value();
}
