package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreImportService;
import genius.project.orchestrate.chore.dto.ChoreImportReport;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ChoreImportWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ChoreImportWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final String PAGE = "/households/" + HOUSEHOLD_ID + "/import";
    private static final byte[] CSV = """
            name,description,recurrenceDays,requiresConfirmation
            Посуд,,1,false
            """.getBytes(StandardCharsets.UTF_8);

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreImportService choreImportService;

    @MockitoBean
    private HouseholdService householdService;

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
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Менеджер обов'язків бачить форму завантаження з CSRF і опис формату")
    void show_Manager_RendersUploadForm() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(true);

        mockMvc.perform(get(PAGE))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreImportWebController.IMPORT_VIEW))
                .andExpect(content().string(containsString("enctype=\"multipart/form-data\"")))
                .andExpect(content().string(containsString("action=\"" + PAGE + "\"")))
                .andExpect(content().string(containsString("name,description,recurrenceDays,requiresConfirmation")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без права керувати обов'язками форми немає, лише пояснення")
    void show_WithoutPermission_HidesForm() throws Exception {
        mockMvc.perform(get(PAGE))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("лише мешканець із правом керувати обов’язками")))
                .andExpect(content().string(not(containsString("enctype=\"multipart/form-data\""))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Успішний імпорт передає вміст файлу і повертає звіт з пропущеними рядками")
    void upload_PassesBytesAndShowsReport() throws Exception {
        ChoreImportReport report = new ChoreImportReport("COMPLETED", 3, 2, 1,
                List.of(new ChoreImportReport.SkippedRow(3, "name must not be blank")));
        when(choreImportService.importChores(eq(HOUSEHOLD_ID), any())).thenReturn(report);

        mockMvc.perform(multipart(PAGE).file(new MockMultipartFile("file", "chores.csv", "text/csv", CSV)).with(csrf()))
                .andExpect(redirectedUrl(PAGE))
                .andExpect(flash().attribute("report", report))
                .andExpect(flash().attribute("successMessage", "Імпорт завершено: додано 2, пропущено рядків — 1."));

        verify(choreImportService).importChores(HOUSEHOLD_ID, CSV);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Звіт показує лічильники та причини пропуску")
    void show_WithReport_RendersSkippedRows() throws Exception {
        ChoreImportReport report = new ChoreImportReport("COMPLETED", 3, 2, 1,
                List.of(new ChoreImportReport.SkippedRow(3, "name must not be blank")));

        mockMvc.perform(get(PAGE).flashAttr("report", report))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Звіт про імпорт")))
                .andExpect(content().string(containsString("name must not be blank")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Неправильний заголовок файлу пояснюється українською")
    void upload_InvalidHeader_ShowsMessage() throws Exception {
        when(choreImportService.importChores(eq(HOUSEHOLD_ID), any()))
                .thenThrow(new ValidationException("INVALID_IMPORT_HEADER", "bad header"));

        mockMvc.perform(multipart(PAGE).file(new MockMultipartFile("file", "chores.csv", "text/csv", CSV)).with(csrf()))
                .andExpect(redirectedUrl(PAGE))
                .andExpect(flash().attribute("errorMessage", ChoreImportWebController.IMPORT_ERRORS.get("INVALID_IMPORT_HEADER")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Завантаження без CSRF відхиляється")
    void upload_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(multipart(PAGE).file(new MockMultipartFile("file", "chores.csv", "text/csv", CSV)))
                .andExpect(status().isForbidden());
        verify(choreImportService, never()).importChores(any(), any());
    }
}
