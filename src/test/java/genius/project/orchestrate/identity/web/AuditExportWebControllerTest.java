package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.audit.AuditExportReport;
import genius.project.orchestrate.audit.AuditExportService;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(AuditExportWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class,
        AuditExportWebControllerTest.FixedClock.class})
class AuditExportWebControllerTest {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private AuditExportService auditExportService;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001", role = "ADMIN")
    @DisplayName("Адміністратор бачить форму з межею за замовчуванням 90 днів тому")
    void show_Admin_RendersFormWithDefaultBoundary() throws Exception {
        mockMvc.perform(get("/admin/audit"))
                .andExpect(status().isOk())
                .andExpect(view().name(AuditExportWebController.AUDIT_VIEW))
                .andExpect(content().string(containsString("value=\"2026-09-07T00:00\"")))
                .andExpect(content().string(containsString("action=\"/admin/audit\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001", role = "ADMIN")
    @DisplayName("Експорт передає межу за київським часом і показує звіт")
    void export_PassesKyivBoundaryAndShowsReport() throws Exception {
        AuditExportReport report = new AuditExportReport("COMPLETED", Instant.parse("2026-08-31T21:00:00Z"),
                "audit-before-2026-08-31.csv", 12, 12, 12, 0);
        when(auditExportService.exportAndPurge(Instant.parse("2026-08-31T21:00:00Z"))).thenReturn(report);

        mockMvc.perform(post("/admin/audit").with(csrf()).param("before", "2026-09-01T00:00"))
                .andExpect(redirectedUrl("/admin/audit"))
                .andExpect(flash().attribute("report", report))
                .andExpect(flash().attribute("successMessage", "Експортовано записів: 12, видалено: 12."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001", role = "ADMIN")
    @DisplayName("Повторний експорт тієї самої межі пояснюється українською")
    void export_AlreadyDone_ShowsMessage() throws Exception {
        when(auditExportService.exportAndPurge(any()))
                .thenThrow(new BusinessRuleViolationException("AUDIT_EXPORT_ALREADY_DONE", "done"));

        mockMvc.perform(post("/admin/audit").with(csrf()).param("before", "2026-09-01T00:00"))
                .andExpect(redirectedUrl("/admin/audit"))
                .andExpect(flash().attribute("errorMessage", "Записи до цієї межі вже експортовано."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-0000000000d3")
    @DisplayName("Звичайний користувач отримує 403 і нічого не експортує")
    void export_User_IsForbidden() throws Exception {
        mockMvc.perform(get("/admin/audit"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/audit").with(csrf()).param("before", "2026-09-01T00:00"))
                .andExpect(status().isForbidden());
        verify(auditExportService, never()).exportAndPurge(any());
    }

    @TestConfiguration
    static class FixedClock {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
        }
    }
}
