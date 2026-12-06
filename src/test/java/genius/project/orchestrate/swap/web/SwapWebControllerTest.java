package genius.project.orchestrate.swap.web;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.common.exception.ForbiddenException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.swap.SwapRequestService;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.dto.SwapRequestRequest;
import genius.project.orchestrate.swap.dto.SwapRequestResponse;
import genius.project.orchestrate.swap.dto.SwapRequestStatusRequest;
import genius.project.orchestrate.swap.dto.SwapRequestUpdateRequest;
import genius.project.orchestrate.user.UserSummary;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(SwapWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class SwapWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final UUID INCOMING_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final UUID OUTGOING_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2");
    private static final String SWAPS = "/households/{h}/chores/{c}/swaps";
    private static final String BACK = "/households/" + HOUSEHOLD_ID + "/chores/" + CHORE_ID + "/swaps";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private SwapRequestService swapRequestService;

    @MockitoBean
    private ChoreClient choreClient;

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
        when(choreClient.nameOf(CHORE_ID)).thenReturn("Винести сміття");
        when(choreClient.participantIdsOf(CHORE_ID)).thenReturn(List.of(USER_ID, OTHER_ID));
        when(choreClient.currentCycleNumber(CHORE_ID)).thenReturn(3);
        when(userClient.displayNamesOf(List.of(OTHER_ID))).thenReturn(Map.of(OTHER_ID, "Богдан"));
        when(swapRequestService.getSwapRequests(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(
                swap(INCOMING_ID, OTHER_ID, "Богдан", USER_ID, "Анна", SwapType.PERMANENT, null),
                swap(OUTGOING_ID, USER_ID, "Анна", OTHER_ID, "Богдан", SwapType.TEMPORARY, 5)));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Сторінка ділить запити на вхідні й власні та пропонує обмін лише з іншими учасниками")
    void show_SplitsIncomingAndOutgoing() throws Exception {
        mockMvc.perform(get(SWAPS, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(SwapWebController.SWAPS_VIEW))
                .andExpect(content().string(containsString("Вхідні запити")))
                .andExpect(content().string(containsString("Прийняти")))
                .andExpect(content().string(containsString("/swaps/" + INCOMING_ID + "/accept")))
                .andExpect(content().string(containsString("/swaps/" + INCOMING_ID + "/reject")))
                .andExpect(content().string(containsString("/swaps/" + OUTGOING_ID + "/edit")))
                .andExpect(content().string(containsString("/swaps/" + OUTGOING_ID + "/delete")))
                .andExpect(content().string(not(containsString("/swaps/" + INCOMING_ID + "/delete"))))
                .andExpect(content().string(containsString("Тимчасовий, цикл 5")))
                .andExpect(content().string(containsString("Постійний")))
                .andExpect(content().string(containsString("value=\"" + OTHER_ID + "\"")))
                .andExpect(content().string(not(containsString("<option value=\"" + USER_ID + "\""))))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Створення тимчасового обміну передає цикл, постійного — без циклу")
    void create_PassesCycleOnlyForTemporary() throws Exception {
        mockMvc.perform(post(SWAPS, HOUSEHOLD_ID, CHORE_ID).with(csrf())
                        .param("receiverUserId", OTHER_ID.toString())
                        .param("swapType", "TEMPORARY")
                        .param("cycleNumber", "5"))
                .andExpect(redirectedUrl(BACK))
                .andExpect(flash().attribute("successMessage", "Запит на обмін надіслано."));
        mockMvc.perform(post(SWAPS, HOUSEHOLD_ID, CHORE_ID).with(csrf())
                        .param("receiverUserId", OTHER_ID.toString())
                        .param("swapType", "PERMANENT")
                        .param("cycleNumber", "5"))
                .andExpect(redirectedUrl(BACK));

        verify(swapRequestService).createSwapRequest(HOUSEHOLD_ID, CHORE_ID,
                new SwapRequestRequest(OTHER_ID, SwapType.TEMPORARY, 5));
        verify(swapRequestService).createSwapRequest(HOUSEHOLD_ID, CHORE_ID,
                new SwapRequestRequest(OTHER_ID, SwapType.PERMANENT, null));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Доменна відмова показується над формою українською, сторінка лишається")
    void create_DomainRejection_ShowsGlobalError() throws Exception {
        when(swapRequestService.createSwapRequest(eq(HOUSEHOLD_ID), eq(CHORE_ID), any()))
                .thenThrow(new ValidationException("MISSING_CYCLE_NUMBER", "missing"));

        mockMvc.perform(post(SWAPS, HOUSEHOLD_ID, CHORE_ID).with(csrf())
                        .param("receiverUserId", OTHER_ID.toString())
                        .param("swapType", "TEMPORARY"))
                .andExpect(status().isOk())
                .andExpect(view().name(SwapWebController.SWAPS_VIEW))
                .andExpect(content().string(containsString("Для тимчасового обміну вкажіть номер циклу.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Форма без отримувача повертає помилку поля, сервіс не викликається")
    void create_WithoutReceiver_ShowsFieldError() throws Exception {
        mockMvc.perform(post(SWAPS, HOUSEHOLD_ID, CHORE_ID).with(csrf()).param("swapType", "PERMANENT"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "receiverUserId"))
                .andExpect(content().string(containsString("Оберіть учасника для обміну")));
        verify(swapRequestService, never()).createSwapRequest(any(), any(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Прийняття і відхилення передають рішення сервісу")
    void respond_PassesDecision() throws Exception {
        mockMvc.perform(post(SWAPS + "/{id}/accept", HOUSEHOLD_ID, CHORE_ID, INCOMING_ID).with(csrf()))
                .andExpect(redirectedUrl(BACK))
                .andExpect(flash().attribute("successMessage", "Обмін прийнято, черга оновлена."));
        mockMvc.perform(post(SWAPS + "/{id}/reject", HOUSEHOLD_ID, CHORE_ID, INCOMING_ID).with(csrf()))
                .andExpect(flash().attribute("successMessage", "Запит на обмін відхилено."));

        verify(swapRequestService).respondToSwapRequest(HOUSEHOLD_ID, CHORE_ID, INCOMING_ID,
                new SwapRequestStatusRequest(SwapRequestStatus.ACCEPTED));
        verify(swapRequestService).respondToSwapRequest(HOUSEHOLD_ID, CHORE_ID, INCOMING_ID,
                new SwapRequestStatusRequest(SwapRequestStatus.REJECTED));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Відповідь на чужий запит сервіс відхиляє з 403")
    void respond_NotReceiver_Returns403() throws Exception {
        when(swapRequestService.respondToSwapRequest(eq(HOUSEHOLD_ID), eq(CHORE_ID), eq(OUTGOING_ID), any()))
                .thenThrow(new ForbiddenException("NOT_SWAP_REQUEST_RECEIVER", "not receiver"));

        mockMvc.perform(post(SWAPS + "/{id}/accept", HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Власний запит можна змінити й видалити")
    void editAndDelete_OwnRequest() throws Exception {
        when(swapRequestService.getSwapRequest(HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID)).thenReturn(
                swap(OUTGOING_ID, USER_ID, "Анна", OTHER_ID, "Богдан", SwapType.TEMPORARY, 5));

        mockMvc.perform(get(SWAPS + "/{id}/edit", HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(SwapWebController.EDIT_VIEW))
                .andExpect(content().string(containsString("value=\"5\"")))
                .andExpect(content().string(containsString("Богдан")));
        mockMvc.perform(post(SWAPS + "/{id}/edit", HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID).with(csrf())
                        .param("swapType", "TEMPORARY")
                        .param("cycleNumber", "6"))
                .andExpect(redirectedUrl(BACK))
                .andExpect(flash().attribute("successMessage", "Запит на обмін змінено."));
        mockMvc.perform(post(SWAPS + "/{id}/delete", HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID).with(csrf()))
                .andExpect(redirectedUrl(BACK));

        verify(swapRequestService).updateSwapRequest(HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID,
                new SwapRequestUpdateRequest(SwapType.TEMPORARY, 6));
        verify(swapRequestService).deleteSwapRequest(HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Зміна з доменною відмовою повертає форму зміни з поясненням")
    void edit_DomainRejection_ReRendersForm() throws Exception {
        when(swapRequestService.getSwapRequest(HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID)).thenReturn(
                swap(OUTGOING_ID, USER_ID, "Анна", OTHER_ID, "Богдан", SwapType.TEMPORARY, 5));
        when(swapRequestService.updateSwapRequest(eq(HOUSEHOLD_ID), eq(CHORE_ID), eq(OUTGOING_ID), any()))
                .thenThrow(new ValidationException("CYCLE_IN_PAST", "past"));

        mockMvc.perform(post(SWAPS + "/{id}/edit", HOUSEHOLD_ID, CHORE_ID, OUTGOING_ID).with(csrf())
                        .param("swapType", "TEMPORARY")
                        .param("cycleNumber", "1"))
                .andExpect(status().isOk())
                .andExpect(view().name(SwapWebController.EDIT_VIEW))
                .andExpect(content().string(containsString("Номер циклу має бути в майбутньому.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Поточний цикл підказується у формі, а без розкладу показується 0")
    void show_HintsCurrentCycle() throws Exception {
        mockMvc.perform(get(SWAPS, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(content().string(containsString("Поточний цикл: <span>3</span>")));

        when(choreClient.currentCycleNumber(CHORE_ID))
                .thenThrow(new ResourceNotFoundException("RESOURCE_NOT_FOUND", "no schedule"));
        mockMvc.perform(get(SWAPS, HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Поточний цикл: <span>0</span>")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Дії з обміном без CSRF відхиляються")
    void actions_WithoutCsrf_AreForbidden() throws Exception {
        mockMvc.perform(post(SWAPS + "/{id}/accept", HOUSEHOLD_ID, CHORE_ID, INCOMING_ID))
                .andExpect(status().isForbidden());
        verify(swapRequestService, never()).respondToSwapRequest(any(), any(), any(), any());
    }

    private static SwapRequestResponse swap(UUID id, UUID from, String fromName, UUID to, String toName,
                                            SwapType type, Integer cycle) {
        return new SwapRequestResponse(id, CHORE_ID, new UserSummary(from, fromName), new UserSummary(to, toName),
                SwapRequestStatus.PENDING, type, cycle, Instant.now());
    }
}
