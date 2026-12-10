package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Винести сміття", "До 20:00", 3, true, ChoreDifficulty.MEDIUM);
    }

    @Test
    @DisplayName("POST передає обрану складність обов'язку")
    void createChore_WithDifficulty_PassesIt() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "Помити вікна")
                        .param("recurrenceDays", "30")
                        .param("difficulty", "HARD"))
                .andExpect(status().isFound());

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Помити вікна", null, 30, false, ChoreDifficulty.HARD);
    }

    @Test
    @DisplayName("форма створення показує вибір складності")
    void showCreateForm_ShowsDifficultyOptions() throws Exception {
        mockMvc.perform(get(BASE_URL + "/new", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"difficulty\"")))
                .andExpect(content().string(containsString("value=\"EASY\"")))
                .andExpect(content().string(containsString("value=\"HARD\"")))
                .andExpect(content().string(containsString("Складна")));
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

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Посуд", null, 1, false, ChoreDifficulty.MEDIUM);
    }

    @Test
    @DisplayName("POST обрізає пробіли в назві, а порожній опис передає як null")
    void createChore_TrimsTextFields() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "  Прибирання  ")
                        .param("description", "   ")
                        .param("recurrenceDays", "7"))
                .andExpect(status().isFound());

        verify(choreLifecycleService).createChore(HOUSEHOLD_ID, "Прибирання", null, 7, false, ChoreDifficulty.MEDIUM);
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

        verify(choreLifecycleService, never()).createChore(any(), anyString(), any(), anyInt(), anyBoolean(), any());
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
                        new CreateChoreForm("Прибирання", "Підлога", "999", true, null)));
    }

    @Test
    @DisplayName("GET .../{choreId}/edit заповнює форму поточними значеннями обов'язку")
    void showEditForm_PrefillsCurrentValues() throws Exception {
        UUID choreId = UUID.randomUUID();
        when(choreLifecycleService.getChore(HOUSEHOLD_ID, choreId)).thenReturn(new ChoreResponse(
                choreId, HOUSEHOLD_ID, "Посуд", "Ввечері", 2, true, false, Instant.now(), null, 0, false, false, ChoreDifficulty.MEDIUM));

        mockMvc.perform(get(BASE_URL + "/{c}/edit", HOUSEHOLD_ID, choreId))
                .andExpect(status().isOk())
                .andExpect(view().name("chores/edit-form"))
                .andExpect(model().attribute("form", new CreateChoreForm("Посуд", "Ввечері", "2", true, null)))
                .andExpect(content().string(containsString(
                        "action=\"/households/" + HOUSEHOLD_ID + "/chores/" + choreId + "/edit\"")))
                .andExpect(content().string(containsString("Видалити обов’язок")));
    }

    @Test
    @DisplayName("POST .../{choreId}/edit зберігає зміни і повертає на сторінку обов'язку")
    void updateChore_SavesAndRedirectsToDetail() throws Exception {
        UUID choreId = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/{c}/edit", HOUSEHOLD_ID, choreId)
                        .param("name", " Посуд ")
                        .param("description", "")
                        .param("recurrenceDays", "4"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/chores/" + choreId))
                .andExpect(flash().attribute("successMessage", "Зміни збережено."));

        verify(choreLifecycleService).updateChore(HOUSEHOLD_ID, choreId, "Посуд", null, 4, false, ChoreDifficulty.MEDIUM);
    }

    @Test
    @DisplayName("POST .../{choreId}/edit з помилками повертає форму зміни, сервіс не викликається")
    void updateChore_WithErrors_ReRendersEditForm() throws Exception {
        UUID choreId = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/{c}/edit", HOUSEHOLD_ID, choreId)
                        .param("name", "")
                        .param("recurrenceDays", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("chores/edit-form"))
                .andExpect(model().attribute("choreId", choreId))
                .andExpect(model().attributeHasFieldErrors("form", "name", "recurrenceDays"));

        verify(choreLifecycleService, never()).updateChore(any(), any(), anyString(), any(), anyInt(), anyBoolean(), any());
    }

    @Test
    @DisplayName("POST .../{choreId}/delete видаляє обов'язок і повертає на дошку")
    void deleteChore_DeletesAndRedirectsToBoard() throws Exception {
        UUID choreId = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/{c}/delete", HOUSEHOLD_ID, choreId))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));

        verify(choreLifecycleService).deleteChore(HOUSEHOLD_ID, choreId);
    }
}
