package genius.project.orchestrate.household.web;

import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.UserSummary;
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

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HouseholdInvitationWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class HouseholdInvitationWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private WebApplicationContext context;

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
    @DisplayName("Створення коду повертає на дошку з новим кодом у повідомленні")
    void create_RedirectsToBoardWithCode() throws Exception {
        when(householdService.createInvitationCode(HOUSEHOLD_ID)).thenReturn(new InvitationCodeResponse(
                "K7M2QX9P", HOUSEHOLD_ID, new UserSummary(USER_ID, "Анна"), Instant.now(), Instant.now()));

        mockMvc.perform(post("/households/{h}/invitation-code", HOUSEHOLD_ID).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", "Створено новий код запрошення: K7M2QX9P."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відкликання коду повертає на дошку")
    void revoke_RedirectsToBoard() throws Exception {
        mockMvc.perform(post("/households/{h}/invitation-code/revoke", HOUSEHOLD_ID).with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));
        verify(householdService).revokeInvitationCode(HOUSEHOLD_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без права INVITE_MEMBERS сервіс відмовляє, відповідь 403")
    void create_WithoutPermission_Returns403() throws Exception {
        doThrow(new AccessDeniedException("denied")).when(householdService).createInvitationCode(HOUSEHOLD_ID);

        mockMvc.perform(post("/households/{h}/invitation-code", HOUSEHOLD_ID).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без CSRF код не створюється")
    void create_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(post("/households/{h}/invitation-code", HOUSEHOLD_ID))
                .andExpect(status().isForbidden());
        verify(householdService, never()).createInvitationCode(HOUSEHOLD_ID);
    }
}
