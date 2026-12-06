package genius.project.orchestrate.user.internal.security;

import genius.project.orchestrate.user.PasswordPolicy;
import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.internal.persistence.SpringDataUserRepository;
import genius.project.orchestrate.user.internal.persistence.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Component
class AdminAccountInitializer implements ApplicationRunner {

    static final String DISPLAY_NAME = "Administrator";

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);

    private final SpringDataUserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    AdminAccountInitializer(SpringDataUserRepository repository,
                            PasswordEncoder passwordEncoder,
                            @Value("${orchestrate.admin.email:}") String email,
                            @Value("${orchestrate.admin.password:}") String password) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(ApplicationArguments args) {
        initialize();
    }

    void initialize() {
        if (email.isEmpty() && password.isEmpty()) {
            log.info("Administrator account is not configured");
            return;
        }
        if (email.isEmpty() || password.isEmpty()) {
            throw new IllegalStateException(
                    "orchestrate.admin.email and orchestrate.admin.password must be set together");
        }
        if (password.length() < PasswordPolicy.MIN_LENGTH || password.length() > PasswordPolicy.MAX_LENGTH) {
            throw new IllegalStateException(
                    "orchestrate.admin.password must be between " + PasswordPolicy.MIN_LENGTH + " and "
                            + PasswordPolicy.MAX_LENGTH + " characters long");
        }

        repository.findByEmail(email).ifPresentOrElse(this::promote, this::create);
    }

    private void create() {
        UserEntity admin = new UserEntity(UUID.randomUUID(), DISPLAY_NAME, email, Instant.now(),
                passwordEncoder.encode(password), UserRole.ADMIN);
        repository.save(admin);
        log.info("Administrator account created: userId={}", admin.getId());
    }

    private void promote(UserEntity existing) {
        boolean changed = false;
        if (existing.getRole() != UserRole.ADMIN) {
            existing.setRole(UserRole.ADMIN);
            changed = true;
        }
        String hash = existing.getPasswordHash();
        if (hash == null || !passwordEncoder.matches(password, hash)) {
            existing.setPasswordHash(passwordEncoder.encode(password));
            changed = true;
        }
        if (changed) {
            repository.save(existing);
            log.info("Administrator account updated: userId={}", existing.getId());
        } else {
            log.info("Administrator account is up to date: userId={}", existing.getId());
        }
    }
}
