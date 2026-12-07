package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.TestcontainersConfiguration;
import genius.project.orchestrate.user.UserService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

import org.springframework.test.web.servlet.MockMvc;

/**
 * Спільна база для інтеграційних тестів Actuator.
 * <p>Піднімає повний контекст застосунку на PostgreSQL 17 із Testcontainers
 * ({@link TestcontainersConfiguration}, з'єднання через {@code @ServiceConnection}) і створює
 * адміністратора Actuator та звичайного користувача для перевірки доступу до ендпоінтів.
 */
@SpringBootTest(properties = {
        "orchestrate.admin.email=" + ActuatorIntegrationTestBase.ADMIN_EMAIL,
        "orchestrate.admin.password=" + ActuatorIntegrationTestBase.ADMIN_PASSWORD
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("integration")
abstract class ActuatorIntegrationTestBase {

    static final String ADMIN_EMAIL = "actuator.admin@orchestrate.test";
    static final String ADMIN_PASSWORD = "actuator-admin-password";
    static final String USER_PASSWORD = "actuator-user-password";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    private UserService userService;

    protected String userEmail;

    @BeforeEach
    void createRegularUser() {
        userEmail = "actuator.user." + UUID.randomUUID() + "@orchestrate.test";
        userService.createUser("Regular User", userEmail, USER_PASSWORD);
    }
}
