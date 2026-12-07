package genius.project.orchestrate.common.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerBodyPathTest {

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
    @DisplayName("an invalid value in a nested object is reported with a dotted path")
    void nestedObjectPath() throws Exception {
        expectInvalidField(send("/probe/body", "{\"inner\":{\"count\":\"x\"}}"), "inner.count");
    }

    @Test
    @DisplayName("an invalid array element is reported with its index and no property name")
    void arrayElementPath() throws Exception {
        expectInvalidField(send("/probe/body", "{\"ids\":[\"nope\"]}"), "ids[0]");
    }

    @Test
    @DisplayName("an invalid value inside an array element is reported with index and property")
    void arrayElementPropertyPath() throws Exception {
        expectInvalidField(
                send("/probe/body", "{\"items\":[{\"count\":1},{\"count\":\"x\"}]}"), "items[1].count");
    }

    private ResultActions send(String url, String json) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static void expectInvalidField(ResultActions actions, String field) throws Exception {
        actions.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST_BODY"))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
    }

    record Inner(int count) {
    }

    record ProbeBody(Inner inner, List<UUID> ids, List<Inner> items) {
    }

    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @PostMapping(value = "/body", consumes = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> body(@RequestBody ProbeBody body) {
            return Map.of("ok", "true");
        }
    }
}
