package genius.project.orchestrate.common.openapi;

import genius.project.orchestrate.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Інтеграційний тест генерації OpenAPI-документації springdoc на реальному контексті.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OpenApiDocumentationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @DisplayName("GET /v3/api-docs повертає специфікацію OpenAPI з метаданими сервісу")
    void apiDocs_ExposeSpecificationWithServiceInfo() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value(org.hamcrest.Matchers.startsWith("3.")))
                .andExpect(jsonPath("$.info.title").value("Orchestrate API"));
    }

    @Test
    @DisplayName("Специфікація містить ендпоінти ключового сценарію")
    void apiDocs_ContainKeyScenarioEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/users'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/households'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/households/join'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/chores'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/chores/{choreId}/completions'].post").exists())
                .andExpect(jsonPath(
                        "$.paths['/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}/confirmation'].post")
                        .exists());
    }

    @Test
    @DisplayName("Схеми моделей містять приклади значень (example)")
    void apiDocs_ContainSchemaExamples() throws Exception {
        String spec = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.UserCreateRequest").exists())
                .andExpect(jsonPath("$.components.schemas.ChoreCreateRequest").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(spec).contains("anna.petrenko@example.com");
        assertThat(spec).contains("Винести сміття");
    }

    @Test
    @DisplayName("Помилкові відповіді описані схемою ProblemDetail (application/problem+json)")
    void apiDocs_DescribeErrorResponsesWithProblemDetail() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.code").exists())
                .andExpect(jsonPath(
                        "$.paths['/api/v1/users'].post.responses['409'].content['application/problem+json']")
                        .exists());
    }

    @Test
    @DisplayName("Специфікація оголошує схему автентифікації через Bearer-токен (JWT)")
    void apiDocs_DeclareBearerSecurityScheme() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"));
    }

    @Test
    @DisplayName("Кожна операція з токеном описує 401, а публічні (вхід, оновлення, вихід, реєстрація) — лише власну причину 401")
    void apiDocs_Describe401ForEveryTokenProtectedOperation() throws Exception {
        String spec = apiDocs();
        Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(spec, "$.paths");
        Set<String> publicOperations = Set.of(
                "post /api/v1/auth/login", "post /api/v1/auth/refresh", "post /api/v1/auth/logout", "post /api/v1/users");

        paths.forEach((path, operations) -> operations.forEach((method, operation) -> {
            String key = method + " " + path;
            Map<String, Object> responses = JsonPath.read(operation, "$.responses");
            if (publicOperations.contains(key)) {
                if (responses.containsKey("401")) {
                    String description = JsonPath.read(operation, "$.responses['401'].description");
                    assertThat(description).as(key).isNotEqualTo(OpenApiConfiguration.UNAUTHORIZED_DESCRIPTION);
                }
            } else {
                assertThat(responses).as(key).containsKey("401");
            }
        }));
    }

    @Test
    @DisplayName("Операції з параметрами шляху описують 400 некоректного параметра")
    void apiDocs_Describe400ForPathParameters() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/chores/{choreId}'].get.responses['400']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/image-analyses'].get.responses['400']")
                        .exists());
    }

    @Test
    @DisplayName("Опис відповідає коду: каскад видалення дому, тег /users/me, 413 і 409 паралельної зміни")
    void apiDocs_MatchCurrentBehaviour() throws Exception {
        String spec = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}'].delete.description")
                        .value(containsString("обов'язки")))
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].get.tags[0]").value("Користувачі"))
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/image-analyses'].post.responses['413']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/chores/{choreId}/swap-requests/{requestId}']"
                        + ".patch.responses['409'].description").value(containsString("CONCURRENT_MODIFICATION")))
                .andExpect(jsonPath("$.paths['/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}"
                        + "/confirmation'].post.responses['409'].description")
                        .value(containsString("CONCURRENT_MODIFICATION")))
                .andExpect(jsonPath("$.components.schemas.ChoreCreateRequest.required").value(hasItem("recurrenceDays")))
                .andExpect(jsonPath("$.components.schemas.ChoreUpdateRequest.required").value(hasItem("recurrenceDays")))
                .andExpect(jsonPath("$.components.schemas.AuthResponse.properties.expiresIn.example").value(300))
                .andReturn().getResponse().getContentAsString();

        assertThat(spec).doesNotContain("X-User-Id");
        assertThat(spec).doesNotContain("\"Authentication\"");
    }

    private String apiDocs() throws Exception {
        return mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
