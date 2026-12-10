package genius.project.orchestrate.common.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(JsonMapper.builder()
                        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)))
                .build();
    }

    @Test
    @DisplayName("невалідний UUID у шляху дає 400 INVALID_PARAMETER_VALUE")
    void invalidUuidInPath() throws Exception {
        expectProblem(mockMvc.perform(get("/probe/items/not-a-uuid")), 400, "INVALID_PARAMETER_VALUE")
                .andExpect(jsonPath("$.instance").value("/probe/items/not-a-uuid"));
    }

    @Test
    @DisplayName("невідоме значення enum у параметрі дає 400 INVALID_PARAMETER_VALUE")
    void unknownEnumInQuery() throws Exception {
        expectProblem(mockMvc.perform(get("/probe/items").param("status", "FOO")), 400, "INVALID_PARAMETER_VALUE");
    }

    @Test
    @DisplayName("відсутній обов'язковий параметр дає 400 MISSING_PARAMETER")
    void missingParameter() throws Exception {
        expectProblem(mockMvc.perform(get("/probe/search")), 400, "MISSING_PARAMETER");
    }

    @Test
    @DisplayName("неприпустимий метод дає 405 METHOD_NOT_ALLOWED")
    void methodNotAllowed() throws Exception {
        expectProblem(mockMvc.perform(patch("/probe/items")), 405, "METHOD_NOT_ALLOWED");
    }

    @Test
    @DisplayName("непідтримуваний тип вмісту дає 415 UNSUPPORTED_MEDIA_TYPE")
    void unsupportedMediaType() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/items")
                .contentType(MediaType.TEXT_PLAIN)
                .content("name")), 415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    @DisplayName("неприйнятний Accept дає 406 NOT_ACCEPTABLE")
    void notAcceptable() throws Exception {
        mockMvc.perform(get("/probe/items").accept(MediaType.IMAGE_PNG))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    @DisplayName("перевищення розміру multipart-запиту дає 413 PAYLOAD_TOO_LARGE")
    void payloadTooLarge() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/upload")), 413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    @DisplayName("коди для статусів без окремого винятку")
    void codeForStatus() {
        assertThat(GlobalExceptionHandler.codeFor(
                        new IllegalStateException(), HttpStatus.SERVICE_UNAVAILABLE))
                .isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(GlobalExceptionHandler.codeFor(
                        new IllegalStateException(), HttpStatus.I_AM_A_TEAPOT))
                .isEqualTo("REQUEST_REJECTED");
    }

    @Test
    @DisplayName("помилка поля містить назву порушеного обмеження")
    void fieldErrorCarriesConstraintCode() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" \"}")), 400, "VALIDATION_FAILED")
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("NotBlank"))
                .andExpect(jsonPath("$.errors[0].message").value("name must not be blank"));
    }

    @Test
    @DisplayName("невідоме поле в тілі називається в errors як UNKNOWN_FIELD")
    void unknownBodyField() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"extra\":1}")), 400, "MALFORMED_REQUEST_BODY")
                .andExpect(jsonPath("$.errors[0].field").value("extra"))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_FIELD"));
    }

    @Test
    @DisplayName("невідоме значення enum у тілі називається в errors як INVALID_VALUE")
    void invalidEnumInBody() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"status\":\"FOO\"}")), 400, "MALFORMED_REQUEST_BODY")
                .andExpect(jsonPath("$.errors[0].field").value("status"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
    }

    @Test
    @DisplayName("невалідний UUID у тілі називається в errors як INVALID_VALUE")
    void invalidUuidInBody() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"ownerId\":\"nope\"}")), 400, "MALFORMED_REQUEST_BODY")
                .andExpect(jsonPath("$.errors[0].field").value("ownerId"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.detail").value(not(
                        containsString("nope"))));
    }

    @Test
    @DisplayName("порушений JSON дає загальну відповідь без errors")
    void brokenJson() throws Exception {
        expectProblem(mockMvc.perform(post("/probe/validated")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":")), 400, "MALFORMED_REQUEST_BODY")
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    private static ResultActions expectProblem(ResultActions actions, int status, String code) throws Exception {
        return actions
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.type").value(startsWith(Problems.TYPE_BASE)));
    }

    enum ProbeStatus { OPEN, CLOSED }

    record ProbeRequest(
            @NotBlank(message = "name must not be blank") String name,
            ProbeStatus status,
            UUID ownerId) {
    }

    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @GetMapping(value = "/items/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> item(@PathVariable UUID id) {
            return Map.of("id", id.toString());
        }

        @GetMapping(value = "/items", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> items(@RequestParam(required = false) ProbeStatus status) {
            return Map.of("status", String.valueOf(status));
        }

        @PostMapping(value = "/items", consumes = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> create(@RequestBody Map<String, String> body) {
            return body;
        }

        @GetMapping("/search")
        Map<String, String> search(@RequestParam String query) {
            return Map.of("query", query);
        }

        @PostMapping(value = "/validated", consumes = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> validated(@Valid @RequestBody ProbeRequest request) {
            return Map.of("name", request.name());
        }

        @PostMapping("/upload")
        Map<String, String> upload() {
            throw new MaxUploadSizeExceededException(5 * 1024 * 1024);
        }
    }
    @Test
    @DisplayName("ConstraintViolationException: 400 із переліком полів")
    void constraintViolation_Returns400WithFieldErrors() {
        jakarta.validation.Validator validator = jakarta.validation.Validation
                .buildDefaultValidatorFactory().getValidator();
        java.util.Set<jakarta.validation.ConstraintViolation<ValidatedBean>> violations =
                validator.validate(new ValidatedBean(""));
        jakarta.servlet.http.HttpServletRequest request =
                org.mockito.Mockito.mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getRequestURI()).thenReturn("/api/v1/validated");

        var response = new GlobalExceptionHandler().handleConstraintViolation(
                new jakarta.validation.ConstraintViolationException(violations), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProperties()).containsKey("errors");
    }

    @Test
    @DisplayName("ServiceUnavailableException: 503 із кодом помилки")
    void serviceUnavailable_Returns503() {
        jakarta.servlet.http.HttpServletRequest request =
                org.mockito.Mockito.mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getRequestURI()).thenReturn("/api/v1/ai");

        var response = new GlobalExceptionHandler().handleServiceUnavailable(
                new ServiceUnavailableException("AI_UNAVAILABLE", "Model is not reachable"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProperties()).containsEntry("code", "AI_UNAVAILABLE");
    }

    /** Бін із порушенням обмеження: потрібен, щоб отримати справжній ConstraintViolation. */
    static class ValidatedBean {

        @NotBlank
        private final String name;

        ValidatedBean(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }
    @Test
    @DisplayName("Нечитабельне тіло без посилання Jackson: 400 без переліку полів")
    void unreadableBodyWithoutJacksonReference_Returns400WithoutFieldErrors() {
        var exception = new org.springframework.http.converter.HttpMessageNotReadableException(
                "broken", new java.io.IOException("stream closed"),
                (org.springframework.http.HttpInputMessage) null);
        var request = new org.springframework.web.context.request.ServletWebRequest(
                new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/items"));

        var response = new GlobalExceptionHandler().handleHttpMessageNotReadable(
                exception, new org.springframework.http.HttpHeaders(),
                HttpStatus.BAD_REQUEST, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isInstanceOf(org.springframework.http.ProblemDetail.class);
        var body = (org.springframework.http.ProblemDetail) response.getBody();
        assertThat(body.getProperties()).containsEntry("code", "MALFORMED_REQUEST_BODY");
        assertThat(body.getProperties()).doesNotContainKey("errors");
    }

    @Test
    @DisplayName("Запит без сервлет-контексту: URI у відповіді порожній, але відповідь будується")
    void requestWithoutServletContext_ReturnsResponse() {
        var request = org.mockito.Mockito.mock(org.springframework.web.context.request.WebRequest.class);
        var exception = new org.springframework.http.converter.HttpMessageNotReadableException(
                "broken", new java.io.IOException("io"),
                (org.springframework.http.HttpInputMessage) null);

        var response = new GlobalExceptionHandler().handleHttpMessageNotReadable(
                exception, new org.springframework.http.HttpHeaders(),
                HttpStatus.BAD_REQUEST, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
