package genius.project.orchestrate.common.openapi;

import genius.project.orchestrate.common.exception.Problems;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import java.util.List;

@Configuration
public class OpenApiConfiguration {

    static final String BEARER_SCHEME = "bearerAuth";
    static final String PROBLEM_DETAIL_SCHEMA = "ProblemDetail";
    static final String PROBLEM_JSON = "application/problem+json";
    static final String UNAUTHORIZED_DESCRIPTION =
            "Токен відсутній, недійсний або прострочений (AUTHENTICATION_REQUIRED / INVALID_TOKEN)";
    static final String BAD_PARAMETER_DESCRIPTION =
            "Некоректний параметр шляху чи запиту (INVALID_PARAMETER_VALUE / MISSING_PARAMETER)";

    @Bean
    public OpenAPI orchestrateOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Orchestrate API")
                        .version("0.0.1")
                        .description("""
                                REST API застосунку Orchestrate — справедливий розподіл побутових обов'язків \
                                між мешканцями спільного домогосподарства: домогосподарства та членство, \
                                обов'язки, ротація відповідального, підтвердження виконання, обмін чергою.

                                **Автентифікація.** Отримайте токен через `POST /api/v1/auth/login`, \
                                натисніть **Authorize** і вставте його. Токен передається в заголовку \
                                `Authorization: Bearer <token>`.

                                **Помилки** повертаються у форматі `application/problem+json` (RFC 9457) \
                                зі стабільним полем `code`. Кожна відповідь містить заголовок `X-Trace-Id` \
                                для кореляції із записами в журналі.""")
                        .contact(new Contact().name("Orchestrate Team")))
                .servers(List.of(new Server()
                        .url("http://localhost:8080")
                        .description("Локальне середовище")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT access token, виданий `POST /api/v1/auth/login`."))
                        .addSchemas(PROBLEM_DETAIL_SCHEMA, problemDetailSchema()));
    }

    @Bean
    public OperationCustomizer problemDetailForErrorResponses() {
        return (operation, handlerMethod) -> {
            ApiResponses responses = responsesOf(operation);
            addMissingErrorResponses(responses, operation, handlerMethod);
            responses.forEach(OpenApiConfiguration::describeErrorResponse);
            return operation;
        };
    }

    private static ApiResponses responsesOf(Operation operation) {
        ApiResponses responses = operation.getResponses();
        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }
        return responses;
    }

    private static void addMissingErrorResponses(ApiResponses responses, Operation operation,
                                                 HandlerMethod handlerMethod) {
        if (requiresToken(handlerMethod) && !responses.containsKey("401")) {
            responses.addApiResponse("401", new ApiResponse().description(UNAUTHORIZED_DESCRIPTION));
        }
        if (hasPathOrQueryParameters(operation) && !responses.containsKey("400")) {
            responses.addApiResponse("400", new ApiResponse().description(BAD_PARAMETER_DESCRIPTION));
        }
    }

    private static void describeErrorResponse(String code, ApiResponse response) {
        if (!code.startsWith("4") && !code.startsWith("5")) {
            return;
        }
        Content content = response.getContent();
        if (content == null) {
            content = new Content();
            response.setContent(content);
        }
        if (!content.containsKey(PROBLEM_JSON)) {
            content.addMediaType(PROBLEM_JSON, new MediaType().schema(new Schema<>().$ref(
                    "#/components/schemas/" + PROBLEM_DETAIL_SCHEMA)));
        }
    }
    static boolean requiresToken(HandlerMethod handlerMethod) {
        return !handlerMethod.hasMethodAnnotation(SecurityRequirements.class)
                && !AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), SecurityRequirements.class);
    }

    private static boolean hasPathOrQueryParameters(Operation operation) {
        List<Parameter> parameters = operation.getParameters();
        return parameters != null && parameters.stream()
                .anyMatch(parameter -> "path".equals(parameter.getIn()) || "query".equals(parameter.getIn()));
    }

    private Schema<?> problemDetailSchema() {
        ArraySchema errors = new ArraySchema();
        errors.setDescription("Помилки полів (400 VALIDATION_FAILED, CONSTRAINT_VIOLATION, MALFORMED_REQUEST_BODY).");
        errors.setItems(new ObjectSchema()
                .addProperty("field", new StringSchema().example("email"))
                .addProperty("code", new StringSchema()
                        .description("Назва порушеного обмеження (NotBlank, Size, Email, NotNull) "
                                + "або INVALID_VALUE / UNKNOWN_FIELD для помилок розбору тіла.")
                        .example("Email"))
                .addProperty("message", new StringSchema()
                        .example("email must be a well-formed email address")));

        return new ObjectSchema()
                .description("Опис помилки за RFC 9457 (Problem Details for HTTP APIs).")
                .addProperty("type", new StringSchema()
                        .example(Problems.typeOf("Resource not found").toString()))
                .addProperty("title", new StringSchema().example("Resource not found"))
                .addProperty("status", new IntegerSchema().example(404))
                .addProperty("detail", new StringSchema()
                        .example("Chore '7c9e6679-7425-40de-944b-e07fc1f90ae7' was not found."))
                .addProperty("instance", new StringSchema()
                        .example("/api/v1/households/3fa85f64-5717-4562-b3fc-2c963f66afa6/chores/7c9e6679-7425-40de-944b-e07fc1f90ae7"))
                .addProperty("code", new StringSchema()
                        .description("Стабільний машинозчитуваний код помилки.")
                        .example("RESOURCE_NOT_FOUND"))
                .addProperty("timestamp", new StringSchema().format("date-time")
                        .example("2026-10-05T10:15:30Z"))
                .addProperty("errors", errors);
    }
}