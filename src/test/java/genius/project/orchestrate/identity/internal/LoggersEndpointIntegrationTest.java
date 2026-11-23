package genius.project.orchestrate.identity.internal;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class LoggersEndpointIntegrationTest extends ActuatorIntegrationTestBase {

    private static final String LOGGER = "genius.project.orchestrate.audit";
    private static final String LOGGER_URL = "/actuator/loggers/" + LOGGER;
    private static final String STARTED = "Audited operation started: action=CREATE_HOUSEHOLD";
    private static final String FINISHED = "Audited operation finished: action=CREATE_HOUSEHOLD";

    @BeforeEach
    void setInfoLevel() throws Exception {
        changeLevel("INFO").andExpect(status().isNoContent());
    }

    @AfterEach
    void restoreInfoLevel() throws Exception {
        changeLevel("INFO").andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("базовий рівень пакета аудиту — INFO")
    void packageLevel_isInfoByDefault() throws Exception {
        mvc.perform(get(LOGGER_URL).with(adminBasic()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configuredLevel").value("INFO"))
                .andExpect(jsonPath("$.effectiveLevel").value("INFO"));
    }

    @Test
    @DisplayName("POST DEBUG змінює рівень пакета без перезапуску")
    void changeLevel_toDebug_isReflected() throws Exception {
        changeLevel("DEBUG").andExpect(status().isNoContent());

        mvc.perform(get(LOGGER_URL).with(adminBasic()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configuredLevel").value("DEBUG"))
                .andExpect(jsonPath("$.effectiveLevel").value("DEBUG"));
    }

    @Test
    @DisplayName("DEBUG-повідомлення аспекту аудиту з'являються в консолі лише після зміни рівня")
    void debugMessages_appearOnlyAfterLevelChange(CapturedOutput output) throws Exception {
        String token = login();

        createHousehold(token, "Before level change");
        assertThat(output.getAll()).doesNotContain(STARTED).doesNotContain(FINISHED);

        changeLevel("DEBUG").andExpect(status().isNoContent());
        createHousehold(token, "After level change");

        assertThat(output.getAll()).contains(STARTED).contains(FINISHED);
    }

    @Test
    @DisplayName("повернення на INFO вимикає DEBUG-повідомлення знову")
    void debugMessages_stopAfterLevelIsRestored(CapturedOutput output) throws Exception {
        String token = login();
        changeLevel("DEBUG").andExpect(status().isNoContent());
        createHousehold(token, "With debug");
        assertThat(output.getAll()).contains(STARTED);

        changeLevel("INFO").andExpect(status().isNoContent());
        int marker = output.getAll().length();
        createHousehold(token, "Without debug");

        assertThat(output.getAll().substring(marker)).doesNotContain(STARTED).doesNotContain(FINISHED);
    }

    @Test
    @DisplayName("configuredLevel=null скидає налаштований рівень пакета")
    void resetLevel_removesConfiguredLevel() throws Exception {
        changeLevel("DEBUG").andExpect(status().isNoContent());

        mvc.perform(post(LOGGER_URL)
                        .with(adminBasic())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configuredLevel\":null}"))
                .andExpect(status().isNoContent());

        mvc.perform(get(LOGGER_URL).with(adminBasic()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configuredLevel").doesNotExist());
    }

    @Test
    @DisplayName("зміна рівня без пароля: 401, рівень не змінюється")
    void changeLevel_whenAnonymous_returnsUnauthorized() throws Exception {
        mvc.perform(post(LOGGER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configuredLevel\":\"DEBUG\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get(LOGGER_URL).with(adminBasic()))
                .andExpect(jsonPath("$.effectiveLevel").value("INFO"));
    }

    @Test
    @DisplayName("зміна рівня звичайним користувачем: 403, рівень не змінюється")
    void changeLevel_whenRegularUser_returnsForbidden() throws Exception {
        mvc.perform(post(LOGGER_URL)
                        .with(httpBasic(userEmail, USER_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configuredLevel\":\"DEBUG\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get(LOGGER_URL).with(adminBasic()))
                .andExpect(jsonPath("$.effectiveLevel").value("INFO"));
    }

    @Test
    @DisplayName("невідомий рівень логування: 400")
    void changeLevel_withUnknownLevel_returnsBadRequest() throws Exception {
        mvc.perform(post(LOGGER_URL)
                        .with(adminBasic())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configuredLevel\":\"LOUD\"}"))
                .andExpect(status().isBadRequest());
    }

    private RequestPostProcessor adminBasic() {
        return httpBasic(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    private ResultActions changeLevel(String level) throws Exception {
        return mvc.perform(post(LOGGER_URL)
                .with(adminBasic())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"configuredLevel\":\"" + level + "\"}"));
    }

    private String login() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + userEmail + "\",\"password\":\"" + USER_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private void createHousehold(String token, String name) throws Exception {
        mvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated());
    }
}
