package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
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
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyBoolean;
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

@WebMvcTest(ChoreConfirmationWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ChoreConfirmationWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final UUID QUIET_CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777778");
    private static final UUID COMPLETION_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

    @MockitoBean
    private ChoreCompletionService choreCompletionService;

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
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(
                chore(CHORE_ID, "Винести сміття", true), chore(QUIET_CHORE_ID, "Полити квіти", false)));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Список показує лише PENDING-виконання і кнопки для чужого виконання за наявності права")
    void list_WithPermission_ShowsDecisionButtons() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.CONFIRM_COMPLETIONS))
                .thenReturn(true);
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                completion(COMPLETION_ID, OTHER_ID, "Богдан", ConfirmationStatus.PENDING),
                completion(UUID.randomUUID(), OTHER_ID, "Старе", ConfirmationStatus.CONFIRMED)));

        mockMvc.perform(get("/households/{h}/confirmations", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreConfirmationWebController.CONFIRMATIONS_VIEW))
                .andExpect(content().string(containsString("Винести сміття")))
                .andExpect(content().string(containsString("Богдан")))
                .andExpect(content().string(not(containsString("Старе"))))
                .andExpect(content().string(containsString("Підтвердити")))
                .andExpect(content().string(containsString("Відхилити")))
                .andExpect(content().string(containsString("id=\"reject-dialog\"")))
                .andExpect(content().string(containsString("name=\"comment\"")))
                .andExpect(content().string(containsString("data-action=\"/households/" + HOUSEHOLD_ID + "/chores/"
                        + CHORE_ID + "/completions/" + COMPLETION_ID + "/confirmation\"")))
                .andExpect(content().string(not(containsString("data-confirm=\"Відхилити"))))
                .andExpect(content().string(containsString("action=\"/households/" + HOUSEHOLD_ID + "/chores/"
                        + CHORE_ID + "/completions/" + COMPLETION_ID + "/confirmation\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
        verify(choreCompletionService, never()).listCompletions(HOUSEHOLD_ID, QUIET_CHORE_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Власне виконання не можна підтвердити: кнопок немає")
    void list_OwnCompletion_HasNoButtons() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.CONFIRM_COMPLETIONS))
                .thenReturn(true);
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                completion(COMPLETION_ID, USER_ID, "Анна", ConfirmationStatus.PENDING)));

        mockMvc.perform(get("/households/{h}/confirmations", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Підтвердити</button>"))))
                .andExpect(content().string(containsString("Власне виконання підтверджує інший мешканець")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без права CONFIRM_COMPLETIONS список лише для перегляду")
    void list_WithoutPermission_IsReadOnly() throws Exception {
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                completion(COMPLETION_ID, OTHER_ID, "Богдан", ConfirmationStatus.PENDING)));

        mockMvc.perform(get("/households/{h}/confirmations", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("У вас немає права підтверджувати виконання")))
                .andExpect(content().string(not(containsString("Відхилити</button>"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожній список показує підказку")
    void list_Empty_ShowsPlaceholder() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of());

        mockMvc.perform(get("/households/{h}/confirmations", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Немає виконань, що очікують підтвердження.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Підтвердження і відхилення передають рішення сервісу й повертають на список")
    void decide_PassesDecisionAndRedirects() throws Exception {
        String url = "/households/{h}/chores/{c}/completions/{id}/confirmation";

        mockMvc.perform(post(url, HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).with(csrf()).param("approved", "true"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/confirmations"))
                .andExpect(flash().attribute("successMessage", "Виконання підтверджено."));
        mockMvc.perform(post(url, HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).with(csrf()).param("approved", "false"))
                .andExpect(flash().attribute("successMessage", "Виконання відхилено. Виконавець отримав сповіщення."));

        verify(choreCompletionService).decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, true, null);
        verify(choreCompletionService).decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, false, null);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відхилення передає коментар перевіряючого сервісу")
    void decide_RejectWithComment_PassesComment() throws Exception {
        mockMvc.perform(post("/households/{h}/chores/{c}/completions/{id}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).with(csrf())
                        .param("approved", "false")
                        .param("comment", "Лишився посуд у мийці"))
                .andExpect(status().isFound());

        verify(choreCompletionService).decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, false,
                "Лишився посуд у мийці");
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Занадто довгий коментар повертає на список з українською помилкою")
    void decide_TooLongComment_ShowsError() throws Exception {
        when(choreCompletionService.decideConfirmation(any(), any(), any(), anyBoolean(), any()))
                .thenThrow(new ValidationException("REJECTION_COMMENT_TOO_LONG", "too long"));

        mockMvc.perform(post("/households/{h}/chores/{c}/completions/{id}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).with(csrf())
                        .param("approved", "false")
                        .param("comment", "x".repeat(600)))
                .andExpect(status().isFound())
                .andExpect(flash().attribute("errorMessage", "Коментар має містити не більше 500 символів."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Спроба підтвердити власне виконання показує українське пояснення")
    void decide_SelfConfirmation_ShowsUkrainianMessage() throws Exception {
        when(choreCompletionService.decideConfirmation(any(), any(), any(), anyBoolean(), any()))
                .thenThrow(new BusinessRuleViolationException("SELF_CONFIRMATION_NOT_ALLOWED", "self"));

        mockMvc.perform(post("/households/{h}/chores/{c}/completions/{id}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).with(csrf()).param("approved", "true"))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("Не можна підтверджувати власне виконання.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Рішення без CSRF відхиляється")
    void decide_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(post("/households/{h}/chores/{c}/completions/{id}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID).param("approved", "true"))
                .andExpect(status().isForbidden());
        verify(choreCompletionService, never()).decideConfirmation(any(), any(), any(), anyBoolean(), any());
    }

    private static ChoreResponse chore(UUID id, String name, boolean pending) {
        return new ChoreResponse(id, HOUSEHOLD_ID, name, null, 7, true, false, Instant.now(),
                new UserSummary(OTHER_ID, "Богдан"), 2, true, pending, ChoreDifficulty.MEDIUM);
    }

    private static CompletionResponse completion(UUID id, UUID by, String name, ConfirmationStatus status) {
        return new CompletionResponse(id, CHORE_ID, new UserSummary(by, name), Instant.now(), status, null, null, null);
    }
}
