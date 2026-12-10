package genius.project.orchestrate.common.openapi;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.web.method.HandlerMethod;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiConfigurationTest {

    private final OperationCustomizer customizer = new OpenApiConfiguration().problemDetailForErrorResponses();

    @Test
    @DisplayName("захищена операція отримує відповідь 401 зі схемою ProblemDetail")
    void securedOperationGets401() throws Exception {
        Operation operation = customizer.customize(new Operation().responses(new ApiResponses()), handler("secured"));

        ApiResponse unauthorized = operation.getResponses().get("401");
        assertThat(unauthorized.getDescription()).isEqualTo(OpenApiConfiguration.UNAUTHORIZED_DESCRIPTION);
        assertThat(unauthorized.getContent()).containsKey(OpenApiConfiguration.PROBLEM_JSON);
    }

    @Test
    @DisplayName("публічна операція з @SecurityRequirements не отримує 401")
    void publicOperationHasNo401() throws Exception {
        Operation operation = customizer.customize(new Operation().responses(new ApiResponses()), handler("open"));

        assertThat(operation.getResponses()).doesNotContainKey("401");
    }

    @Test
    @DisplayName("наявний опис 401 не перезаписується")
    void existing401IsKept() throws Exception {
        ApiResponses responses = new ApiResponses()
                .addApiResponse("401", new ApiResponse().description("Невірні облікові дані"));

        Operation operation = customizer.customize(new Operation().responses(responses), handler("secured"));

        assertThat(operation.getResponses().get("401").getDescription()).isEqualTo("Невірні облікові дані");
    }

    @Test
    @DisplayName("операція з параметром шляху або запиту отримує відповідь 400")
    void operationWithParametersGets400() throws Exception {
        Operation withPath = new Operation().responses(new ApiResponses())
                .addParametersItem(new Parameter().in("path").name("householdId"));
        Operation withHeaderOnly = new Operation().responses(new ApiResponses())
                .addParametersItem(new Parameter().in("header").name("X-Trace-Id"));

        assertThat(customizer.customize(withPath, handler("secured")).getResponses().get("400").getDescription())
                .isEqualTo(OpenApiConfiguration.BAD_PARAMETER_DESCRIPTION);
        assertThat(customizer.customize(withHeaderOnly, handler("secured")).getResponses())
                .doesNotContainKey("400");
    }

    @Test
    @DisplayName("наявний опис 400 не перезаписується")
    void existing400IsKept() throws Exception {
        Operation operation = new Operation()
                .responses(new ApiResponses().addApiResponse("400", new ApiResponse().description("Помилка валідації")))
                .addParametersItem(new Parameter().in("query").name("status"));

        assertThat(customizer.customize(operation, handler("secured")).getResponses().get("400").getDescription())
                .isEqualTo("Помилка валідації");
    }

    private static HandlerMethod handler(String name) throws NoSuchMethodException {
        return new HandlerMethod(new Probe(), Probe.class.getDeclaredMethod(name));
    }

    static class Probe {

        void secured() {
            // Empty on purpose: the method exists only as a HandlerMethod target.
        }

        @SecurityRequirements
        void open() {
            // Empty on purpose: the method exists only as a HandlerMethod target.
        }
    }
}
