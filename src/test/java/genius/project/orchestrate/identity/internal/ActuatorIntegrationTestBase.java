package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:actuator-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
                + "DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "orchestrate.admin.email=" + ActuatorIntegrationTestBase.ADMIN_EMAIL,
        "orchestrate.admin.password=" + ActuatorIntegrationTestBase.ADMIN_PASSWORD
})
@AutoConfigureMockMvc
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
