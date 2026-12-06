package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreLifecycleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ChoreWebController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChoreWebControllerTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final String BASE_URL = "/households/{householdId}/chores";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

    @Test
    @DisplayName("GET /households/{id}/chores перенаправляє на дошку дому, сервіс не викликається")
    void chores_RedirectsToBoard() throws Exception {
        mockMvc.perform(get(BASE_URL, HOUSEHOLD_ID))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));

        verifyNoInteractions(choreLifecycleService);
    }

    @Test
    @DisplayName("GET /households/{id}/chores/new віддає порожню форму зі значеннями за замовчуванням")
    void showCreateForm_ReturnsEmptyForm() throws Exception {
        mockMvc.perform(get(BASE_URL + "/new", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name("chores/create-form"))
                .andExpect(model().attribute("householdId", HOUSEHOLD_ID))
                .andExpect(model().attribute("form", CreateChoreForm.empty()))
                .andExpect(model().hasNoErrors());
    }

    @Test
    @DisplayName("GET /households/{id}/chores/new нічого не створює в сервісі")
    void showCreateForm_DoesNotTouchService() throws Exception {
        mockMvc.perform(get(BASE_URL + "/new", HOUSEHOLD_ID)).andExpect(status().isOk());

        verifyNoInteractions(choreLifecycleService);
    }

    @Test
    @DisplayName("GET з некоректним UUID дому не доходить до сервісу")
    void chores_WithMalformedHouseholdId_DoesNotCallService() throws Exception {
        mockMvc.perform(get(BASE_URL, "not-a-uuid"))
                .andExpect(status().is4xxClientError());

        verifyNoInteractions(choreLifecycleService);
    }

    // ---------- POST /households/{id}/chores ----------

    @Test
    @DisplayName("POST з коректними даними створює обов'язок і перенаправляє на дошку (PRG)")
    void createChore_WithValidForm_CreatesAndRedirectsToBoard() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Винести сміття")
                        .param("description", "До 20:00")
                        .param("recurrenceDays", "3")
                        .param("requiresConfirmation", "true"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Винести сміття", "До 20:00", 3, true);
    }

    @Test
    @DisplayName("PRG: успіх кладе flash-повідомлення, а не query-параметр")
    void createChore_OnSuccess_SetsFlashMessageWithoutQueryParams() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Винести сміття")
                        .param("recurrenceDays", "3"))
                .andExpect(status().isFound())
                .andExpect(flash().attribute("successMessage", "Обов’язок «Винести сміття» створено."))
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));
    }

    @Test
    @DisplayName("PRG: за помилок валідації flash-повідомлення немає")
    void createChore_OnValidationError_HasNoFlashMessage() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "")
                        .param("recurrenceDays", "7"))
                .andExpect(status().isOk())
                .andExpect(flash().attributeCount(0));
    }

    @Test
    @DisplayName("POST без прапорця підтвердження передає requiresConfirmation=false")
    void createChore_WithoutCheckbox_PassesFalse() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Посуд")
                        .param("recurrenceDays", "1"))
                .andExpect(status().isFound());

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Посуд", null, 1, false);
    }

    @Test
    @DisplayName("POST обрізає пробіли в назві, а порожній опис передає як null")
    void createChore_TrimsTextFields() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "  Прибирання  ")
                        .param("description", "   ")
                        .param("recurrenceDays", "7"))
                .andExpect(status().isFound());

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Прибирання", null, 7, false);
    }

    @Test
    @DisplayName("POST з порожньою назвою повертає ту саму форму з помилкою поля name, без редиректу")
    void createChore_WithBlankName_ReRendersFormWithErrors() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "   ")
                        .param("recurrenceDays", "7"))
                .andExpect(status().isOk())
                .andExpect(view().name("chores/create-form"))
                .andExpect(model().attribute("householdId", HOUSEHOLD_ID))
                .andExpect(model().attributeHasFieldErrors("form", "name"));

        verifyNoInteractions(choreLifecycleService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "366", "abc", "3.5", "-1", ""})
    @DisplayName("POST з некоректним інтервалом повертає форму з помилкою recurrenceDays")
    void createChore_WithInvalidRecurrence_ReRendersFormWithErrors(String recurrenceDays) throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Прибирання")
                        .param("recurrenceDays", recurrenceDays))
                .andExpect(status().isOk())
                .andExpect(view().name("chores/create-form"))
                .andExpect(model().attributeHasFieldErrors("form", "recurrenceDays"));

        verify(choreLifecycleService, never()).createChore(any(), anyString(), any(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("POST з назвою понад 120 символів відхиляється")
    void createChore_WithTooLongName_IsRejected() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "а".repeat(121))
                        .param("recurrenceDays", "7"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "name"));

        verifyNoInteractions(choreLifecycleService);
    }

    @Test
    @DisplayName("після помилки валідації форма зберігає введені значення")
    void createChore_OnError_KeepsSubmittedValues() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Прибирання")
                        .param("description", "Підлога")
                        .param("recurrenceDays", "999")
                        .param("requiresConfirmation", "true"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("form",
                        new CreateChoreForm("Прибирання", "Підлога", "999", true)));
    }
}
