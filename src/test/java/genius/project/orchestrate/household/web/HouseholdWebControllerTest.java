package genius.project.orchestrate.household.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.AwaitingConfirmation;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.MyChore;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.UpcomingTurn;
import genius.project.orchestrate.household.HouseholdOverviewContributor;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;

import genius.project.orchestrate.household.MembershipPermission;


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
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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

@WebMvcTest(HouseholdWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class HouseholdWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private HouseholdService householdService;

    @MockitoBean
    private HouseholdOverviewContributor overviewContributor;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Адреса сайту / перенаправляє авторизованого користувача на список домогосподарств")
    void root_Authenticated_RedirectsToHouseholds() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/households"));
    }

    @Test
    @DisplayName("Адреса сайту / без сесії веде на сторінку входу")
    void root_Anonymous_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Список показує домогосподарства користувача з роллю і посиланням на дошку обов'язків")
    void list_ShowsHouseholds() throws Exception {
        Instant now = Instant.now();
        when(householdService.listHouseholdsOfUser(USER_ID))
                .thenReturn(List.of(new UserHouseholdResponse(
                        HOUSEHOLD_ID, "Квартира", true, MembershipPermission.all(), now)));

        mockMvc.perform(get("/households"))
                .andExpect(status().isOk())
                .andExpect(view().name("households/list"))
                .andExpect(content().string(containsString("Квартира")))
                .andExpect(content().string(containsString("Власник")))
                .andExpect(content().string(containsString("href=\"/households/" + HOUSEHOLD_ID + "/board\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожній список показує пояснення замість таблиці")
    void list_Empty_ShowsPlaceholder() throws Exception {
        when(householdService.listHouseholdsOfUser(any())).thenReturn(List.of());

        mockMvc.perform(get("/households"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ви ще не належите до жодного домогосподарства.")))
                .andExpect(content().string(not(containsString("<table"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Назва домогосподарства з HTML екранується, скрипт не виконується")
    void list_EscapesHouseholdName() throws Exception {
        Instant now = Instant.now();
        when(householdService.listHouseholdsOfUser(USER_ID))
                .thenReturn(List.of(new UserHouseholdResponse(
                        HOUSEHOLD_ID, "<script>alert(1)</script>", false, Set.of(), now)));

        mockMvc.perform(get("/households"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))));
    }

    @Test
    @DisplayName("Анонімний запит перенаправляється на сторінку входу")
    void list_Anonymous_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/households"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Список містить створення дому і форму приєднання за кодом з токеном CSRF")
    void list_ShowsCreateLinkAndJoinForm() throws Exception {
        when(householdService.listHouseholdsOfUser(any())).thenReturn(List.of());

        mockMvc.perform(get("/households"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/households/new\"")))
                .andExpect(content().string(containsString("action=\"/households/join\"")))
                .andExpect(content().string(containsString("name=\"code\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Приєднання за дійсним кодом перенаправляє на дошку дому")
    void join_ValidCode_RedirectsToBoard() throws Exception {
        when(householdService.joinByInvitationCode("K7M2QX9P")).thenReturn(new MembershipResponse(
                HOUSEHOLD_ID, new UserSummary(USER_ID, "Анна"), MembershipPermission.defaultForNewMember(), Instant.now()));

        mockMvc.perform(post("/households/join").with(csrf()).param("code", " K7M2QX9P "))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"))
                .andExpect(flash().attribute("successMessage", "Ви приєдналися до домогосподарства."));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожній код повертає список з помилкою поля, сервіс не викликається")
    void join_BlankCode_ShowsFieldError() throws Exception {
        when(householdService.listHouseholdsOfUser(any())).thenReturn(List.of());

        mockMvc.perform(post("/households/join").with(csrf()).param("code", "  "))
                .andExpect(status().isOk())
                .andExpect(view().name("households/list"))
                .andExpect(content().string(containsString("Введіть код запрошення")));
        verify(householdService, never()).joinByInvitationCode(any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Неіснуючий або прострочений код показується українською біля поля")
    void join_UnknownOrExpiredCode_ShowsFieldError() throws Exception {
        when(householdService.listHouseholdsOfUser(any())).thenReturn(List.of());
        when(householdService.joinByInvitationCode("NOPE"))
                .thenThrow(new ResourceNotFoundException("INVITATION_CODE_NOT_FOUND", "missing"));
        when(householdService.joinByInvitationCode("OLD"))
                .thenThrow(new BusinessRuleViolationException("INVITATION_CODE_EXPIRED", "expired"));

        mockMvc.perform(post("/households/join").with(csrf()).param("code", "NOPE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Код запрошення не знайдено. Перевірте написання.")))
                .andExpect(content().string(containsString("value=\"NOPE\"")));
        mockMvc.perform(post("/households/join").with(csrf()).param("code", "OLD"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Строк дії коду запрошення минув")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Приєднання без CSRF відхиляється")
    void join_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(post("/households/join").param("code", "K7M2QX9P"))
                .andExpect(status().isForbidden());
        verify(householdService, never()).joinByInvitationCode(any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Картка дому показує мої обов'язки, виконання на підтвердженні та наступні черги")
    void list_ShowsChoreOverviewPerHousehold() throws Exception {
        UUID dishes = UUID.randomUUID();
        UUID trash = UUID.randomUUID();
        Instant expected = Instant.parse("2026-12-14T10:00:00Z");
        when(householdService.listHouseholdsOfUser(USER_ID)).thenReturn(List.of(new UserHouseholdResponse(
                HOUSEHOLD_ID, "Квартира", false, Set.of(), Instant.now())));
        when(overviewContributor.overviewAttributes(List.of(HOUSEHOLD_ID))).thenReturn(Map.of("choreOverviews",
                Map.of(HOUSEHOLD_ID, new HouseholdChoresOverview(HOUSEHOLD_ID,
                        List.of(new MyChore(dishes, "Посуд", true), new MyChore(trash, "Сміття", false)),
                        List.of(new AwaitingConfirmation(dishes, "Посуд", Instant.parse("2026-12-10T16:00:00Z"))),
                        List.of(new UpcomingTurn(dishes, "Посуд", 0, 3, Instant.now()),
                                new UpcomingTurn(trash, "Сміття", 2, 4, expected))))));

        mockMvc.perform(get("/households"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("мої обов’язки")))
                .andExpect(content().string(containsString("чекають підтвердження")))
                .andExpect(content().string(containsString("Мої наступні черги")))
                .andExpect(content().string(containsString("Ваша черга зараз")))
                .andExpect(content().string(containsString("2-й у черзі з 4")))
                .andExpect(content().string(containsString("Очікують підтвердження")))
                .andExpect(content().string(containsString("/households/" + HOUSEHOLD_ID + "/chores/" + trash)));
    }
}
