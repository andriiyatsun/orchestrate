package genius.project.orchestrate.aianalysis.web;

import genius.project.orchestrate.aianalysis.SuggestionTransferService;
import genius.project.orchestrate.aianalysis.SuggestionTransferService.TransferResult;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

@WebMvcTest(SuggestionTransferWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class SuggestionTransferWebControllerTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ANALYSIS_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private SuggestionTransferService suggestionTransferService;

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
    @DisplayName("вибрані пропозиції додаються на дошку")
    void transfer_Created_RedirectsToBoard() throws Exception {
        when(suggestionTransferService.transfer(HOUSEHOLD_ID, ANALYSIS_ID, List.of(0, 2)))
                .thenReturn(new TransferResult(2, false));

        mockMvc.perform(post("/households/{h}/photos/{a}/chores", HOUSEHOLD_ID, ANALYSIS_ID).with(csrf())
                        .param("suggestion", "0", "2"))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", "Додано обов’язків на дошку: 2."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("без права керувати обов'язками користувач бачить, що надіслав пропозиції")
    void transfer_Proposed_ShowsProposalMessage() throws Exception {
        when(suggestionTransferService.transfer(HOUSEHOLD_ID, ANALYSIS_ID, List.of(1)))
                .thenReturn(new TransferResult(1, true));

        mockMvc.perform(post("/households/{h}/photos/{a}/chores", HOUSEHOLD_ID, ANALYSIS_ID).with(csrf())
                        .param("suggestion", "1"))
                .andExpect(flash().attribute("successMessage", "Надіслано адміністраторам пропозицій: 1."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("без вибору повертає на сторінку аналізу з поясненням")
    void transfer_NothingSelected_ReturnsToAnalysis() throws Exception {
        when(suggestionTransferService.transfer(eq(HOUSEHOLD_ID), eq(ANALYSIS_ID), any()))
                .thenThrow(new ValidationException("NO_SUGGESTIONS_SELECTED", "none"));

        mockMvc.perform(post("/households/{h}/photos/{a}/chores", HOUSEHOLD_ID, ANALYSIS_ID).with(csrf()))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/photos/" + ANALYSIS_ID))
                .andExpect(flash().attribute("errorMessage", "Позначте хоча б один запропонований обов’язок."));
    }
}
