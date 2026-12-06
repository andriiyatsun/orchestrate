package genius.project.orchestrate.user.internal.security;

import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.internal.persistence.SpringDataUserRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dev-профіль створює тестових користувачів після міграцій, тож роль адміністратора
 * для {@code dev.admin} виставляється окремо, коли застосунок уже піднявся.
 */
@Component
@Profile("dev")
class DevAdminRoleAssignment {

    static final String DEV_ADMIN_EMAIL = "dev.admin@orchestrate.test";

    private final SpringDataUserRepository repository;

    DevAdminRoleAssignment(SpringDataUserRepository repository) {
        this.repository = repository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    void assignAdminRole() {
        repository.findByEmail(DEV_ADMIN_EMAIL)
                .filter(user -> user.getRole() != UserRole.ADMIN)
                .ifPresent(user -> user.setRole(UserRole.ADMIN));
    }
}
