package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.identity.JwtValidatorService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DevToolsSecurityConfigurationTest {

    @TestComponent
    @RestController
    static class FakeApiDocsController {

        @GetMapping("/v3/api-docs")
        String apiDocs() {
            return "{}";
        }
    }

    @Nested
    @WebMvcTest(controllers = FakeApiDocsController.class)
    @Import({SecurityWebMvcTestConfiguration.class, DevToolsSecurityConfiguration.class, FakeApiDocsController.class})
    @ActiveProfiles("dev")
    class DevProfile {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private JwtValidatorService jwtValidatorService;

        @MockitoBean
        private UserDetailsService userDetailsService;

        @Test
        @DisplayName("у dev специфікація OpenAPI відкривається без входу")
        void apiDocs_OpenWithoutLogin() throws Exception {
            mockMvc.perform(get("/v3/api-docs"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("{}"));
        }

        @Test
        @DisplayName("у dev запити на запис до шляхів Swagger заборонені")
        void apiDocs_WriteDenied() throws Exception {
            mockMvc.perform(post("/v3/api-docs"))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @WebMvcTest(controllers = FakeApiDocsController.class)
    @Import({SecurityWebMvcTestConfiguration.class, DevToolsSecurityConfiguration.class, FakeApiDocsController.class})
    class DefaultProfile {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private JwtValidatorService jwtValidatorService;

        @MockitoBean
        private UserDetailsService userDetailsService;

        @Test
        @DisplayName("поза dev специфікація вимагає входу у веб-інтерфейс")
        void apiDocs_RequireLogin() throws Exception {
            mockMvc.perform(get("/v3/api-docs"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }
    }
}
