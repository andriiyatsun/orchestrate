package genius.project.orchestrate.identity.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActuatorSecurityIntegrationTest extends ActuatorIntegrationTestBase {

    @Test
    @DisplayName("health без автентифікації: 200 і лише загальний статус")
    void health_whenAnonymous_returnsOkWithoutDetails() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("health від ADMIN: показано компоненти")
    void health_whenAdmin_showsComponents() throws Exception {
        mvc.perform(get("/actuator/health").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }

    @Test
    @DisplayName("health від звичайного користувача: 200 без деталей")
    void health_whenRegularUser_hidesDetails() throws Exception {
        mvc.perform(get("/actuator/health").with(httpBasic(userEmail, USER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("info без автентифікації: 200")
    void info_whenAnonymous_returnsOk() throws Exception {
        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("Orchestrate"))
                .andExpect(jsonPath("$.app.description").isNotEmpty())
                .andExpect(jsonPath("$.build.artifact").value("orchestrate"))
                .andExpect(jsonPath("$.build.version").isNotEmpty())
                .andExpect(jsonPath("$.java.version").isNotEmpty())
                .andExpect(jsonPath("$.env").doesNotExist());
    }

    @Test
    @DisplayName("loggers без автентифікації: 401 із викликом Basic")
    void loggers_whenAnonymous_returnsUnauthorized() throws Exception {
        mvc.perform(get("/actuator/loggers"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("Basic")));
    }

    @Test
    @DisplayName("metrics без автентифікації: 401")
    void metrics_whenAnonymous_returnsUnauthorized() throws Exception {
        mvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("loggers з хибним паролем адміністратора: 401")
    void loggers_whenWrongPassword_returnsUnauthorized() throws Exception {
        mvc.perform(get("/actuator/loggers").with(httpBasic(ADMIN_EMAIL, "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("loggers від звичайного користувача: 403")
    void loggers_whenRegularUser_returnsForbidden() throws Exception {
        mvc.perform(get("/actuator/loggers").with(httpBasic(userEmail, USER_PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("loggers від ADMIN: 200")
    void loggers_whenAdmin_returnsOk() throws Exception {
        mvc.perform(get("/actuator/loggers").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels").isArray());
    }

    @Test
    @DisplayName("metrics від ADMIN: 200")
    void metrics_whenAdmin_returnsOk() throws Exception {
        mvc.perform(get("/actuator/metrics").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names").isArray());
    }

    @Test
    @DisplayName("неекспонований env: 401 без пароля, 404 для ADMIN")
    void env_isNotExposed() throws Exception {
        mvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("неекспонований beans для ADMIN: 404")
    void beans_isNotExposed() throws Exception {
        mvc.perform(get("/actuator/beans").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("бізнес-API без JWT: 401")
    void businessApi_whenNoToken_returnsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/households"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("облікові дані Actuator (Basic) не відкривають бізнес-API")
    void businessApi_whenBasicCredentials_returnsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/households").with(httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }
}
