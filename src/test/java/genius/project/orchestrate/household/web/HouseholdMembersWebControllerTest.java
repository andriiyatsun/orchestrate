package genius.project.orchestrate.household.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.household.dto.MembershipResponse;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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

@WebMvcTest(HouseholdMembersWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class HouseholdMembersWebControllerTest {

    private static final UUID OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID RESIDENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final String BASE = "/households/{h}";
    private static final String BACK = "/households/" + HOUSEHOLD_ID + "/members";
    private static final String SETTINGS = "/households/" + HOUSEHOLD_ID + "/settings";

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
        when(householdService.getHousehold(HOUSEHOLD_ID)).thenReturn(new HouseholdResponse(
                HOUSEHOLD_ID, "Квартира", new UserSummary(OWNER_ID, "Анна"), Instant.now()));
        when(householdService.listMembers(HOUSEHOLD_ID)).thenReturn(List.of(
                new MembershipResponse(HOUSEHOLD_ID, new UserSummary(OWNER_ID, "Анна"), MembershipPermission.all(), Instant.now()),
                new MembershipResponse(HOUSEHOLD_ID, new UserSummary(RESIDENT_ID, "Богдан"),
                        EnumSet.of(MembershipPermission.CONFIRM_COMPLETIONS), Instant.now())));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Власник бачить права мешканців і кнопки вилучення")
    void owner_SeesManagementForms() throws Exception {
        when(householdService.hasPermission(HOUSEHOLD_ID, OWNER_ID, MembershipPermission.MANAGE_MEMBERS))
                .thenReturn(true);

        mockMvc.perform(get(BASE + "/members", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(HouseholdMembersWebController.MEMBERS_VIEW))
                .andExpect(content().string(containsString("Богдан")))
                .andExpect(content().string(containsString("/members/" + RESIDENT_ID + "/permissions")))
                .andExpect(content().string(containsString("/members/" + RESIDENT_ID + "/remove")))
                .andExpect(content().string(not(containsString("/members/" + OWNER_ID + "/remove"))))
                .andExpect(content().string(containsString("value=\"CONFIRM_COMPLETIONS\" checked=\"checked\"")))
                .andExpect(content().string(not(containsString("Перейменувати дім"))))
                .andExpect(content().string(containsString("href=\"" + SETTINGS + "\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Власник у налаштуваннях бачить перейменування, передачу власності й видалення з попередженням")
    void ownerSettings_ShowManagementForms() throws Exception {
        mockMvc.perform(get(BASE + "/settings", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(HouseholdMembersWebController.SETTINGS_VIEW))
                .andExpect(content().string(containsString("Перейменувати дім")))
                .andExpect(content().string(containsString("value=\"Квартира\"")))
                .andExpect(content().string(containsString("Передати право власності")))
                .andExpect(content().string(containsString("value=\"" + RESIDENT_ID + "\"")))
                .andExpect(content().string(containsString("знищує всю історію дому")))
                .andExpect(content().string(not(containsString("Вийти з дому</button>"))))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("Мешканцю в налаштуваннях доступний лише вихід з дому")
    void residentSettings_ShowOnlyLeave() throws Exception {
        mockMvc.perform(get(BASE + "/settings", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Вийти з дому</button>")))
                .andExpect(content().string(containsString("Власник дому: Анна.")))
                .andExpect(content().string(not(containsString("Перейменувати дім"))))
                .andExpect(content().string(not(containsString("Видалити домогосподарство</button>"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("Мешканець без прав бачить лише список мешканців і їхні права")
    void resident_SeesReadOnlyList() throws Exception {
        mockMvc.perform(get(BASE + "/members", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Підтверджувати виконання")))
                .andExpect(content().string(not(containsString("/remove\""))))
                .andExpect(content().string(not(containsString("/permissions\""))))
                .andExpect(content().string(not(containsString("Перейменувати дім"))))
                .andExpect(content().string(not(containsString("Видалити домогосподарство</button>"))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Зміна прав передає обрані права, порожній вибір знімає всі")
    void updatePermissions_PassesSelectedSet() throws Exception {
        mockMvc.perform(post(BASE + "/members/{u}/permissions", HOUSEHOLD_ID, RESIDENT_ID).with(csrf())
                        .param("permissions", "MANAGE_CHORES", "CONFIRM_COMPLETIONS"))
                .andExpect(redirectedUrl(BACK))
                .andExpect(flash().attribute("successMessage", "Права мешканця оновлено."));
        mockMvc.perform(post(BASE + "/members/{u}/permissions", HOUSEHOLD_ID, RESIDENT_ID).with(csrf()))
                .andExpect(redirectedUrl(BACK));

        verify(householdService).updatePermissions(HOUSEHOLD_ID, RESIDENT_ID,
                EnumSet.of(MembershipPermission.MANAGE_CHORES, MembershipPermission.CONFIRM_COMPLETIONS));
        verify(householdService).updatePermissions(HOUSEHOLD_ID, RESIDENT_ID, Set.of());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Спроба ескалації прав показує українське пояснення")
    void updatePermissions_Escalation_ShowsMessage() throws Exception {
        when(householdService.updatePermissions(any(), any(), any()))
                .thenThrow(new BusinessRuleViolationException("PERMISSION_ESCALATION_NOT_ALLOWED", "escalation"));

        mockMvc.perform(post(BASE + "/members/{u}/permissions", HOUSEHOLD_ID, RESIDENT_ID).with(csrf())
                        .param("permissions", "MANAGE_MEMBERS"))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("Не можна надавати або відбирати права, яких у вас немає.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Вилучення повертає до мешканців, передача власності й перейменування — до налаштувань")
    void memberActions_RedirectBack() throws Exception {
        mockMvc.perform(post(BASE + "/members/{u}/remove", HOUSEHOLD_ID, RESIDENT_ID).with(csrf()))
                .andExpect(redirectedUrl(BACK));
        mockMvc.perform(post(BASE + "/ownership", HOUSEHOLD_ID).with(csrf())
                        .param("newOwnerUserId", RESIDENT_ID.toString()))
                .andExpect(redirectedUrl(SETTINGS))
                .andExpect(flash().attribute("successMessage", "Право власності передано."));
        mockMvc.perform(post(BASE + "/rename", HOUSEHOLD_ID).with(csrf()).param("name", "  Дача "))
                .andExpect(redirectedUrl(SETTINGS));

        verify(householdService).removeMember(HOUSEHOLD_ID, RESIDENT_ID, false);
        verify(householdService).transferOwnership(HOUSEHOLD_ID, RESIDENT_ID);
        verify(householdService).renameHousehold(HOUSEHOLD_ID, "Дача");
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожня назва при перейменуванні дає помилку поля")
    void rename_Blank_ShowsFieldError() throws Exception {
        mockMvc.perform(post(BASE + "/rename", HOUSEHOLD_ID).with(csrf()).param("name", " "))
                .andExpect(status().isOk())
                .andExpect(view().name(HouseholdMembersWebController.SETTINGS_VIEW))
                .andExpect(content().string(containsString("Назва домогосподарства є обов’язковою")));
        verify(householdService, never()).renameHousehold(any(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000002")
    @DisplayName("Вихід з дому веде на список домогосподарств")
    void leave_RedirectsToHouseholds() throws Exception {
        mockMvc.perform(post(BASE + "/leave", HOUSEHOLD_ID).with(csrf()))
                .andExpect(redirectedUrl("/households"))
                .andExpect(flash().attribute("successMessage", "Ви вийшли з домогосподарства."));
        verify(householdService).removeMember(HOUSEHOLD_ID, RESIDENT_ID, false);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Власник з іншими мешканцями не може просто вийти: пояснення українською")
    void leave_OwnerWithResidents_ShowsMessage() throws Exception {
        doThrow(new BusinessRuleViolationException("OWNER_MUST_TRANSFER_OWNERSHIP", "transfer"))
                .when(householdService).removeMember(HOUSEHOLD_ID, OWNER_ID, false);

        mockMvc.perform(post(BASE + "/leave", HOUSEHOLD_ID).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("Спершу передайте власність")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Видалення без підтвердження не виконується, з підтвердженням веде на список домів")
    void delete_RequiresConfirmation() throws Exception {
        mockMvc.perform(post(BASE + "/delete", HOUSEHOLD_ID).with(csrf()))
                .andExpect(redirectedUrl(SETTINGS))
                .andExpect(flash().attributeExists("errorMessage"));
        verify(householdService, never()).deleteHousehold(any());

        mockMvc.perform(post(BASE + "/delete", HOUSEHOLD_ID).with(csrf()).param("confirmed", "true"))
                .andExpect(redirectedUrl("/households"));
        verify(householdService).deleteHousehold(HOUSEHOLD_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дії з мешканцями без CSRF відхиляються")
    void actions_WithoutCsrf_AreForbidden() throws Exception {
        mockMvc.perform(post(BASE + "/members/{u}/remove", HOUSEHOLD_ID, RESIDENT_ID))
                .andExpect(status().isForbidden());
        verify(householdService, never()).removeMember(any(), any(), anyBoolean());
    }
}
