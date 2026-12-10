package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.UserSummary;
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
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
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

@WebMvcTest(ChoreDetailWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ChoreDetailWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID NEWCOMER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final String DETAIL = "/households/{h}/chores/{c}";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

    @MockitoBean
    private ChoreParticipantService choreParticipantService;

    @MockitoBean
    private ChoreCompletionService choreCompletionService;

    @MockitoBean
    private RotationService rotationService;

    @MockitoBean
    private HouseholdService householdService;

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
        when(choreLifecycleService.getChore(HOUSEHOLD_ID, CHORE_ID)).thenReturn(new ChoreResponse(
                CHORE_ID, HOUSEHOLD_ID, "Винести сміття", "До 20:00", 3, true, false, Instant.now(),
                new UserSummary(OTHER_ID, "Богдан"), 1, false, false, ChoreDifficulty.MEDIUM));
        when(choreParticipantService.listParticipants(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                new ParticipantResponse(CHORE_ID, new UserSummary(OTHER_ID, "Богдан"), false, Instant.now())));
        when(choreParticipantService.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.of(
                new AssignmentResponse(CHORE_ID, new UserSummary(OTHER_ID, "Богдан"), 4, Instant.now(), null, false)));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Сторінка обов'язку показує опис, відповідального, групу і кнопку приєднання")
    void show_RendersChoreAndGroup() throws Exception {
        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreDetailWebController.DETAIL_VIEW))
                .andExpect(content().string(containsString("Винести сміття")))
                .andExpect(content().string(containsString("До 20:00")))
                .andExpect(content().string(containsString("Потребує підтвердження")))
                .andExpect(content().string(containsString("Богдан")))
                .andExpect(content().string(containsString("Приєднатися до групи")))
                .andExpect(content().string(containsString("site-header")))
                .andExpect(content().string(not(containsString("Додати мешканця"))))
                .andExpect(content().string(not(containsString("Вилучити</button>"))));
        verify(householdService, never()).memberIdsOf(HOUSEHOLD_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожня група показує, що відповідального немає")
    void show_EmptyGroup_SaysNoResponsible() throws Exception {
        when(choreParticipantService.listParticipants(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of());
        when(choreParticipantService.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Немає відповідального: група виконання порожня")))
                .andExpect(content().string(containsString("У групі ще немає учасників.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник групи бачить «Вийти з групи» замість приєднання")
    void show_Joined_ShowsLeaveButton() throws Exception {
        when(choreParticipantService.listParticipants(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                new ParticipantResponse(CHORE_ID, new UserSummary(USER_ID, "Анна"), false, Instant.now())));

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Вийти з групи")))
                .andExpect(content().string(containsString(
                        "href=\"/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID + "/swaps\"")))
                .andExpect(content().string(not(containsString("Приєднатися до групи"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("З правом ASSIGN_PARTICIPANTS можна додати мешканця, якого ще немає в групі")
    void show_WithAssignPermission_ListsCandidates() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.ASSIGN_PARTICIPANTS))
                .thenReturn(true);
        when(householdService.memberIdsOf(HOUSEHOLD_ID)).thenReturn(List.of(OTHER_ID, NEWCOMER_ID));
        when(userClient.displayNamesOf(List.of(NEWCOMER_ID))).thenReturn(Map.of(NEWCOMER_ID, "Віра"));

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Додати мешканця")))
                .andExpect(content().string(containsString("value=\"" + NEWCOMER_ID + "\"")))
                .andExpect(content().string(not(containsString("value=\"" + OTHER_ID + "\""))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("З правом MANAGE_CHORES можна вилучити іншого учасника")
    void show_WithManageChores_ShowsRemoveButton() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(true);

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Вилучити</button>")))
                .andExpect(content().string(containsString(
                        "/chores/" + CHORE_ID + "/participants/" + OTHER_ID + "/remove")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Приєднання, додавання і вилучення повертають на сторінку обов'язку")
    void groupActions_RedirectBackToChore() throws Exception {
        when(choreParticipantService.addParticipant(HOUSEHOLD_ID, CHORE_ID, NEWCOMER_ID)).thenReturn(
                new ParticipantResponse(CHORE_ID, new UserSummary(NEWCOMER_ID, "Віра"), true, Instant.now()));
        String back = "/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID;

        mockMvc.perform(post(DETAIL + "/participants/me", HOUSEHOLD_ID, CHORE_ID).with(csrf()))
                .andExpect(redirectedUrl(back))
                .andExpect(flash().attribute("successMessage", "Ви приєдналися до групи виконання."));
        mockMvc.perform(post(DETAIL + "/participants", HOUSEHOLD_ID, CHORE_ID).with(csrf())
                        .param("userId", NEWCOMER_ID.toString()))
                .andExpect(redirectedUrl(back))
                .andExpect(flash().attribute("successMessage", "До групи додано: Віра."));
        mockMvc.perform(post(DETAIL + "/participants/{u}/remove", HOUSEHOLD_ID, CHORE_ID, USER_ID).with(csrf()))
                .andExpect(redirectedUrl(back))
                .andExpect(flash().attribute("successMessage", "Ви вийшли з групи виконання."));
        mockMvc.perform(post(DETAIL + "/participants/{u}/remove", HOUSEHOLD_ID, CHORE_ID, OTHER_ID).with(csrf()))
                .andExpect(flash().attribute("successMessage", "Учасника вилучено з групи виконання."));

        verify(choreParticipantService).joinChore(HOUSEHOLD_ID, CHORE_ID);
        verify(choreParticipantService).removeMember(HOUSEHOLD_ID, CHORE_ID, USER_ID);
        verify(choreParticipantService).removeMember(HOUSEHOLD_ID, CHORE_ID, OTHER_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Додавання без права сервіс відхиляє з 403")
    void add_WithoutPermission_Returns403() throws Exception {
        doThrow(new AccessDeniedException("denied"))
                .when(choreParticipantService).addParticipant(HOUSEHOLD_ID, CHORE_ID, NEWCOMER_ID);

        mockMvc.perform(post(DETAIL + "/participants", HOUSEHOLD_ID, CHORE_ID).with(csrf())
                        .param("userId", NEWCOMER_ID.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дії з групою без CSRF відхиляються")
    void groupActions_WithoutCsrf_AreForbidden() throws Exception {
        mockMvc.perform(post(DETAIL + "/participants/me", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isForbidden());
        verify(choreParticipantService, never()).joinChore(HOUSEHOLD_ID, CHORE_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Сторінка показує чергу ротації з поточним відповідальним і номер циклу")
    void show_RendersRotation() throws Exception {
        when(rotationService.getScheduleInHousehold(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.of(
                new RotationScheduleResponse(CHORE_ID,
                        List.of(new UserSummary(OTHER_ID, "Богдан"), new UserSummary(NEWCOMER_ID, "Віра")),
                        new UserSummary(OTHER_ID, "Богдан"), 4, Instant.now())));

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Ротація")))
                .andExpect(content().string(containsString("Віра")))
                .andExpect(content().string(containsString("class=\"current\"")))
                .andExpect(content().string(containsString("Поточний цикл: <span>4</span>")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Історія показує статуси, а видалити можна лише власне непідтверджене виконання")
    void show_RendersHistoryWithDeleteForOwnPending() throws Exception {
        UUID own = UUID.fromString("99999999-9999-9999-9999-999999999991");
        UUID foreign = UUID.fromString("99999999-9999-9999-9999-999999999992");
        UUID confirmed = UUID.fromString("99999999-9999-9999-9999-999999999993");
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                completion(own, USER_ID, ConfirmationStatus.PENDING, "2026-12-05T10:00:00Z"),
                completion(foreign, OTHER_ID, ConfirmationStatus.REJECTED, "2026-12-04T10:00:00Z"),
                completion(confirmed, USER_ID, ConfirmationStatus.CONFIRMED, "2026-12-03T10:00:00Z")));

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Очікує підтвердження")))
                .andExpect(content().string(containsString("Відхилено")))
                .andExpect(content().string(containsString("Підтверджено")))
                .andExpect(content().string(containsString("/completions/" + own + "/delete")))
                .andExpect(content().string(not(containsString("/completions/" + foreign + "/delete"))))
                .andExpect(content().string(not(containsString("/completions/" + confirmed + "/delete"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Менеджер обов'язків бачить посилання «Змінити» і може видалити чуже відхилене виконання")
    void show_ManagerSeesEditAndForeignDelete() throws Exception {
        UUID foreign = UUID.fromString("99999999-9999-9999-9999-999999999992");
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(true);
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                completion(foreign, OTHER_ID, ConfirmationStatus.REJECTED, "2026-12-04T10:00:00Z")));

        mockMvc.perform(get(DETAIL, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString(
                        "href=\"/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID + "/edit\"")))
                .andExpect(content().string(containsString("/completions/" + foreign + "/delete")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Видалення виконання повертає на сторінку обов'язку")
    void deleteCompletion_RedirectsBack() throws Exception {
        UUID completionId = UUID.fromString("99999999-9999-9999-9999-999999999991");

        mockMvc.perform(post(DETAIL + "/completions/{id}/delete", HOUSEHOLD_ID, CHORE_ID, completionId).with(csrf()))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID))
                .andExpect(flash().attribute("successMessage", "Запис про виконання видалено."));
        verify(choreCompletionService).deleteCompletion(HOUSEHOLD_ID, CHORE_ID, completionId);
    }

    private static CompletionResponse completion(UUID id, UUID by, ConfirmationStatus status, String at) {
        return new CompletionResponse(id, CHORE_ID, new UserSummary(by, "Хтось"), Instant.parse(at), status,
                null, null, null);
    }

}
