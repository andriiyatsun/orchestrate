package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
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

@WebMvcTest(ChoreProposalWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ChoreProposalWebControllerTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID PROPOSAL_ID = UUID.fromString("88888888-8888-8888-8888-888888888888");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreProposalService choreProposalService;

    @MockitoBean
    private UserClient userClient;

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
    @DisplayName("форма пропозиції показує поля обов'язку і складність")
    void proposeForm_ShowsFields() throws Exception {
        mockMvc.perform(get("/households/{h}/chores/propose", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreProposalWebController.PROPOSE_FORM_VIEW))
                .andExpect(content().string(containsString("Надіслати пропозицію")))
                .andExpect(content().string(containsString("Складна")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("надсилання пропозиції передає дані сервісу і повертає на дошку")
    void propose_Valid_CallsServiceAndRedirects() throws Exception {
        mockMvc.perform(post("/households/{h}/chore-proposals", HOUSEHOLD_ID).with(csrf())
                        .param("name", "Помити вікна")
                        .param("recurrenceDays", "30")
                        .param("difficulty", "HARD"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", containsString("Помити вікна")));

        verify(choreProposalService).propose(HOUSEHOLD_ID, "Помити вікна", null, 30, false, ChoreDifficulty.HARD);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("пропозиція без назви повертає форму з помилкою")
    void propose_BlankName_ShowsForm() throws Exception {
        mockMvc.perform(post("/households/{h}/chore-proposals", HOUSEHOLD_ID).with(csrf())
                        .param("name", "")
                        .param("recurrenceDays", "7"))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreProposalWebController.PROPOSE_FORM_VIEW));

        verify(choreProposalService, never()).propose(any(), any(), any(), anyInt(), anyBoolean(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("прийняття пропозиції додає обов'язок і показує повідомлення")
    void accept_CreatesChore() throws Exception {
        when(choreProposalService.accept(HOUSEHOLD_ID, PROPOSAL_ID)).thenReturn(new ChoreResponse(
                UUID.randomUUID(), HOUSEHOLD_ID, "Помити вікна", null, 30, false, false, Instant.now(),
                null, 0, false, false, ChoreDifficulty.HARD));

        mockMvc.perform(post("/households/{h}/chore-proposals/{p}/accept", HOUSEHOLD_ID, PROPOSAL_ID).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", containsString("Помити вікна")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("відхилення пропозиції викликає сервіс")
    void reject_CallsService() throws Exception {
        mockMvc.perform(post("/households/{h}/chore-proposals/{p}/reject", HOUSEHOLD_ID, PROPOSAL_ID).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", "Пропозицію відхилено."));

        verify(choreProposalService).reject(HOUSEHOLD_ID, PROPOSAL_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000003")
    @DisplayName("без права керувати обов'язками рішення по пропозиції заборонене")
    void accept_WithoutPermission_Returns403() throws Exception {
        when(choreProposalService.accept(HOUSEHOLD_ID, PROPOSAL_ID)).thenThrow(new AccessDeniedException("denied"));

        mockMvc.perform(post("/households/{h}/chore-proposals/{p}/accept", HOUSEHOLD_ID, PROPOSAL_ID).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("вже розглянута пропозиція дає зрозуміле повідомлення")
    void accept_AlreadyDecided_ShowsMessage() throws Exception {
        when(choreProposalService.accept(HOUSEHOLD_ID, PROPOSAL_ID)).thenThrow(
                new BusinessRuleViolationException("CHORE_PROPOSAL_ALREADY_DECIDED", "decided"));

        mockMvc.perform(post("/households/{h}/chore-proposals/{p}/accept", HOUSEHOLD_ID, PROPOSAL_ID).with(csrf()))
                .andExpect(content().string(containsString("Цю пропозицію вже розглянули.")));
    }
}
