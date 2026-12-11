package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.chore.exception.NotCurrentResponsibleException;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ForbiddenException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.exception.HouseholdNotFoundException;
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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ChoreWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class WebErrorAdviceTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreLifecycleService choreLifecycleService;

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
    @WithUserPrincipal
    @DisplayName("Неіснуючий дім у веб-сторінці дає 404 з HTML-шаблоном, а не JSON")
    void unknownHousehold_Returns404Page() throws Exception {
        when(createChore())
                .thenThrow(new HouseholdNotFoundException(HOUSEHOLD_ID));

        mockMvc.perform(submitChore())
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/404"))
                .andExpect(content().string(containsString("Сторінку не знайдено")));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Заборонена дія у веб-сторінці дає сторінку 403")
    void forbiddenAction_Returns403Page() throws Exception {
        when(createChore())
                .thenThrow(new ForbiddenException("MISSING_PERMISSION", "Немає права"));

        mockMvc.perform(submitChore())
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Помилка валідації у веб-сторінці дає 400 із загальним українським текстом без тексту винятку")
    void validationError_Returns400Page() throws Exception {
        when(createChore())
                .thenThrow(new ValidationException("INVALID", "Некоректний інтервал"));

        mockMvc.perform(submitChore())
                .andExpect(status().isBadRequest())
                .andExpect(view().name("error/error"))
                .andExpect(content().string(containsString("дані запиту некоректні")))
                .andExpect(content().string(not(containsString("Некоректний інтервал"))));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Порушення бізнес-правила показує український текст за кодом без ідентифікаторів")
    void businessRule_ShowsUkrainianTextByCode() throws Exception {
        UUID userId = UUID.fromString("3fa85f64-5717-4562-b3fc-2c963f66afa6");
        when(createChore()).thenThrow(new NotCurrentResponsibleException(userId));

        mockMvc.perform(submitChore())
                .andExpect(status().isConflict())
                .andExpect(view().name("error/error"))
                .andExpect(content().string(containsString("Ви вже не відповідальні за цей обов’язок")))
                .andExpect(content().string(not(containsString(userId.toString()))));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Невідомий код бізнес-правила показує загальне прохання оновити сторінку")
    void businessRule_UnknownCode_ShowsGenericText() throws Exception {
        when(createChore()).thenThrow(new BusinessRuleViolationException("SOMETHING_NEW", "Internal detail"));

        mockMvc.perform(submitChore())
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("стан даних змінився. Оновіть сторінку.")))
                .andExpect(content().string(not(containsString("Internal detail"))));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Несподіваний збій у веб-сторінці дає сторінку 500 без деталей")
    void unexpectedError_Returns500Page() throws Exception {
        when(createChore())
                .thenThrow(new IllegalStateException("db is down"));

        mockMvc.perform(submitChore())
                .andExpect(status().isInternalServerError())
                .andExpect(view().name("error/5xx"))
                .andExpect(content().string(not(containsString("db is down"))));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("Одночасна зміна даних дає сторінку 409 із проханням оновити сторінку")
    void concurrentModification_Returns409Page() throws Exception {
        when(createChore())
                .thenThrow(new ObjectOptimisticLockingFailureException("Chore", HOUSEHOLD_ID));

        mockMvc.perform(submitChore())
                .andExpect(status().isConflict())
                .andExpect(view().name("error/error"))
                .andExpect(content().string(containsString(
                        "Дані вже змінено іншим запитом. Оновіть сторінку та повторіть дію.")));
    }

    private ChoreResponse createChore() {
        return choreLifecycleService.createChore(any(), any(), any(), anyInt(), anyBoolean(), any());
    }

    private static MockHttpServletRequestBuilder submitChore() {
        return post("/households/{id}/chores", HOUSEHOLD_ID)
                .with(csrf())
                .param("name", "Посуд")
                .param("recurrenceDays", "7");
    }
}
