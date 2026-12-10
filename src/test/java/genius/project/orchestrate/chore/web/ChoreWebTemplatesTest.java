package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreLifecycleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChoreWebController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChoreWebTemplatesTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final String BASE_URL = "/households/{householdId}/chores";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

    // ---------- create-form.html ----------

    @Test
    @DisplayName("create-form.html: форма постить на /households/{id}/chores і містить усі поля")
    void createForm_RendersFieldsAndAction() throws Exception {
        mockMvc.perform(get(BASE_URL + "/new", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/households/" + HOUSEHOLD_ID + "/chores\"")))
                .andExpect(content().string(containsString("method=\"post\"")))
                .andExpect(content().string(containsString("name=\"name\"")))
                .andExpect(content().string(containsString("name=\"description\"")))
                .andExpect(content().string(containsString("name=\"recurrenceDays\"")))
                .andExpect(content().string(containsString("name=\"requiresConfirmation\"")))
                .andExpect(content().string(containsString("value=\"7\"")))
                .andExpect(content().string(not(containsString("field-error"))));
    }

    @Test
    @DisplayName("create-form.html: сторінка підключає спільний шаблон, а «Скасувати» веде на дошку")
    void createForm_UsesLayoutAndCancelsToBoard() throws Exception {
        mockMvc.perform(get(BASE_URL + "/new", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("site-header")))
                .andExpect(content().string(containsString("/css/app.css")))
                .andExpect(content().string(containsString("href=\"/households/" + HOUSEHOLD_ID + "/board\"")));
    }

    @Test
    @DisplayName("create-form.html: помилки валідації з'являються під полями, введені значення зберігаються")
    void createForm_OnValidationErrors_ShowsMessagesAndKeepsValues() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "")
                        .param("description", "Підлога у вітальні")
                        .param("recurrenceDays", "400"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Назва обов’язку є обов’язковою")))
                .andExpect(content().string(containsString("Інтервал має бути цілим числом від 1 до 365")))
                .andExpect(content().string(containsString("Підлога у вітальні")))
                .andExpect(content().string(containsString("value=\"400\"")))
                .andExpect(content().string(containsString("is-invalid")));
    }

    @Test
    @DisplayName("create-form.html: введена назва з HTML екранується при поверненні форми")
    void createForm_EscapesSubmittedValue() throws Exception {
        mockMvc.perform(post(BASE_URL, HOUSEHOLD_ID)
                        .param("name", "\"><script>alert(1)</script>")
                        .param("recurrenceDays", "999"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(content().string(containsString("&lt;script&gt;")));
    }
}
