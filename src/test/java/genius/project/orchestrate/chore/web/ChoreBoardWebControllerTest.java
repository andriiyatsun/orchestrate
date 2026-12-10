package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.chore.ChoreProposalStatus;
import genius.project.orchestrate.chore.dto.ChoreProposalResponse;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.ActiveInvitationCode;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.client.UserClient;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChoreBoardWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ChoreBoardWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

    @MockitoBean
    private ChoreParticipantService choreParticipantService;

    @MockitoBean
    private ChoreCompletionService choreCompletionService;

    @MockitoBean
    private HouseholdService householdService;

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
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(chore(HOUSEHOLD_ID)));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник з правом MANAGE_CHORES бачить кнопку створення обов'язку")
    void board_WithManageChores_ShowsCreateButton() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(true);

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Додати обов’язок")))
                .andExpect(content().string(containsString("Приєднатися")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник без права MANAGE_CHORES не бачить кнопки створення")
    void board_WithoutManageChores_HidesCreateButton() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(false);

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Додати обов’язок"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відмова сервісу в доступі до дошки показується як 403")
    void board_AccessDenied_Returns403() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenThrow(new AccessDeniedException("denied"));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Приєднання виконує сервіс і повертає на дошку")
    void join_Member_JoinsAndRedirects() throws Exception {
        when(choreParticipantService.joinChore(HOUSEHOLD_ID, CHORE_ID))
                .thenReturn(new ParticipantResponse(CHORE_ID, new UserSummary(USER_ID, null), false, Instant.now()));

        mockMvc.perform(post("/households/{h}/chores/{c}/join", HOUSEHOLD_ID, CHORE_ID).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));
        verify(choreParticipantService).joinChore(HOUSEHOLD_ID, CHORE_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Обов'язок із чужого дому: сервіс повідомляє 404")
    void complete_ChoreFromOtherHousehold_Returns404() throws Exception {
        doThrow(ResourceNotFoundException.of("chore", CHORE_ID))
                .when(choreCompletionService).markCompleted(HOUSEHOLD_ID, CHORE_ID);

        mockMvc.perform(post("/households/{h}/chores/{c}/completions", HOUSEHOLD_ID, CHORE_ID).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дошка бере відповідального й стан зі списку обов'язків без окремих запитів")
    void board_UsesStateFromChoreList() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(new ChoreResponse(
                CHORE_ID, HOUSEHOLD_ID, "Винести сміття", null, 7, true, false, Instant.now(),
                new UserSummary(USER_ID, "Анна Петренко"), 2, true, false, ChoreDifficulty.MEDIUM)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Анна Петренко")))
                .andExpect(content().string(containsString("Ви відповідальні")))
                .andExpect(content().string(containsString("Позначити виконаним")))
                .andExpect(content().string(not(containsString("Приєднатися"))));
        verifyNoInteractions(choreParticipantService);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Виконання, що очікує підтвердження, ховає кнопку повторної відмітки")
    void board_PendingCompletion_HidesMarkButton() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(new ChoreResponse(
                CHORE_ID, HOUSEHOLD_ID, "Винести сміття", null, 7, true, false, Instant.now(),
                new UserSummary(USER_ID, "Анна Петренко"), 1, true, true, ChoreDifficulty.MEDIUM)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Очікує підтвердження")))
                .andExpect(content().string(not(containsString("Позначити виконаним"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дошка показує опис, інтервал і виділяє обов'язок без учасників")
    void board_ShowsDescriptionIntervalAndAttention() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(new ChoreResponse(
                CHORE_ID, HOUSEHOLD_ID, "Посуд", "Після вечері", 3, false, true, Instant.now(),
                null, 0, false, false, ChoreDifficulty.MEDIUM)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Після вечері")))
                .andExpect(content().string(containsString("кожні 3 дн.")))
                .andExpect(content().string(containsString("needs-attention")))
                .andExpect(content().string(containsString("Потребує уваги")))
                .andExpect(content().string(containsString("site-header")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожня дошка показує підказку замість таблиці")
    void board_WithoutChores_ShowsEmptyState() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of());

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ще немає обов’язків")))
                .andExpect(content().string(not(containsString("<table"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Flash-повідомлення після створення обов'язку показується на дошці")
    void board_ShowsFlashMessage() throws Exception {
        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID)
                        .flashAttr("successMessage", "Обов’язок «Посуд» створено."))
                .andExpect(content().string(containsString("alert-success")))
                .andExpect(content().string(containsString("Обов’язок «Посуд» створено.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Текст користувача на дошці екранується")
    void board_EscapesUserProvidedText() throws Exception {
        when(choreLifecycleService.listChores(HOUSEHOLD_ID)).thenReturn(List.of(new ChoreResponse(
                CHORE_ID, HOUSEHOLD_ID, "<script>alert(1)</script>", null, 7, false, true, Instant.now(),
                null, 0, false, false, ChoreDifficulty.MEDIUM)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник з правом INVITE_MEMBERS бачить чинний код запрошення і кнопку відкликання")
    void board_WithInvitePermission_ShowsActiveCode() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.INVITE_MEMBERS))
                .thenReturn(true);
        when(householdService.activeInvitationCode(HOUSEHOLD_ID)).thenReturn(Optional.of(
                new ActiveInvitationCode("K7M2QX9P", Instant.parse("2026-12-14T08:00:00Z"))));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Код запрошення")))
                .andExpect(content().string(containsString("K7M2QX9P")))
                .andExpect(content().string(containsString(
                        "action=\"/households/" + HOUSEHOLD_ID + "/invitation-code/revoke\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без чинного коду учасник з правом INVITE_MEMBERS бачить кнопку створення")
    void board_WithInvitePermission_NoCode_ShowsCreateButton() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.INVITE_MEMBERS))
                .thenReturn(true);
        when(householdService.activeInvitationCode(HOUSEHOLD_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Створити код запрошення")))
                .andExpect(content().string(containsString(
                        "action=\"/households/" + HOUSEHOLD_ID + "/invitation-code\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без права INVITE_MEMBERS блоку коду запрошення немає і код не читається")
    void board_WithoutInvitePermission_HidesCode() throws Exception {
        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Код запрошення"))));
        verify(householdService, never()).activeInvitationCode(HOUSEHOLD_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відмітка з підтвердженням повідомляє, що виконання очікує підтвердження")
    void complete_Pending_SaysAwaitingConfirmation() throws Exception {
        when(choreCompletionService.markCompleted(HOUSEHOLD_ID, CHORE_ID)).thenReturn(completion(ConfirmationStatus.PENDING));

        mockMvc.perform(post("/households/{h}/chores/{c}/completions", HOUSEHOLD_ID, CHORE_ID).with(csrf()))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", "Виконання відмічено й очікує підтвердження."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відмітка без підтвердження повідомляє просто про відмітку")
    void complete_NotRequired_SaysMarked() throws Exception {
        when(choreCompletionService.markCompleted(HOUSEHOLD_ID, CHORE_ID))
                .thenReturn(completion(ConfirmationStatus.NOT_REQUIRED));

        mockMvc.perform(post("/households/{h}/chores/{c}/completions", HOUSEHOLD_ID, CHORE_ID).with(csrf()))
                .andExpect(flash().attribute("successMessage", "Виконання відмічено."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дошка веде на сторінку підтвердження виконань")
    void board_LinksToConfirmations() throws Exception {
        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(content().string(containsString("href=\"/households/" + HOUSEHOLD_ID + "/confirmations\"")))
                .andExpect(content().string(containsString("href=\"/households/" + HOUSEHOLD_ID + "/members\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Назва обов'язку на дошці веде на його сторінку")
    void board_ChoreNameLinksToDetail() throws Exception {
        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(content().string(containsString(
                        "href=\"/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID + "\"")));
    }

    private static CompletionResponse completion(ConfirmationStatus status) {
        return new CompletionResponse(UUID.randomUUID(), CHORE_ID, new UserSummary(USER_ID, "Анна"), Instant.now(),
                status, null, null, null);
    }

    private static ChoreResponse chore(UUID householdId) {
        return new ChoreResponse(CHORE_ID, householdId, "Винести сміття", null, 7, false, true, Instant.now(),
                null, 0, false, false, ChoreDifficulty.MEDIUM);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник без права MANAGE_CHORES бачить кнопку пропозиції та статус своїх пропозицій")
    void board_WithoutManageChores_ShowsProposeButtonAndOwnProposals() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(false);
        when(choreProposalService.listOwn(HOUSEHOLD_ID)).thenReturn(List.of(proposal(ChoreProposalStatus.PENDING)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Запропонувати обов’язок")))
                .andExpect(content().string(containsString("Мої пропозиції")))
                .andExpect(content().string(containsString("На розгляді")));
        verify(choreProposalService, never()).listPending(HOUSEHOLD_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Учасник з правом MANAGE_CHORES бачить пропозиції мешканців з кнопками рішення")
    void board_WithManageChores_ShowsPendingProposals() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES))
                .thenReturn(true);
        when(choreProposalService.listPending(HOUSEHOLD_ID)).thenReturn(List.of(proposal(ChoreProposalStatus.PENDING)));

        mockMvc.perform(get("/households/{id}/board", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Пропозиції мешканців")))
                .andExpect(content().string(containsString("Помити вікна")))
                .andExpect(content().string(containsString("Від: Олег")))
                .andExpect(content().string(containsString("/chore-proposals/")))
                .andExpect(content().string(not(containsString("Запропонувати обов’язок"))));
    }

    private static ChoreProposalResponse proposal(ChoreProposalStatus status) {
        return new ChoreProposalResponse(UUID.randomUUID(), HOUSEHOLD_ID,
                new UserSummary(UUID.randomUUID(), "Олег"), "Помити вікна", null, 30, false,
                ChoreDifficulty.HARD, status, Instant.now(), null, null, null);
    }
}
