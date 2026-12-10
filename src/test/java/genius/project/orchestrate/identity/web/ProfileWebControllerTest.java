package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.UserAccountSummary;
import genius.project.orchestrate.user.UserService;
import genius.project.orchestrate.user.exception.EmailAlreadyTakenException;
import genius.project.orchestrate.user.exception.InvalidOldPasswordException;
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

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ProfileWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class ProfileWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String NEW_PASSWORD = "correct-horse-battery-7";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private JwtValidatorService jwtValidatorService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(userService.accountOf(USER_ID)).thenReturn(new UserAccountSummary(USER_ID, "Анна", "anna@example.com"));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Профіль показує поточні дані й три форми з CSRF")
    void show_RendersForms() throws Exception {
        mockMvc.perform(get("/profile"))
                .andExpect(status().isOk())
                .andExpect(view().name(ProfileWebController.PROFILE_VIEW))
                .andExpect(content().string(containsString("value=\"Анна\"")))
                .andExpect(content().string(containsString("value=\"anna@example.com\"")))
                .andExpect(content().string(containsString("action=\"/profile/password\"")))
                .andExpect(content().string(containsString("action=\"/profile/delete\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    @DisplayName("Без входу профіль недоступний")
    void anonymous_IsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Збереження профілю оновлює ім'я й пошту")
    void update_SavesProfile() throws Exception {
        mockMvc.perform(post("/profile").with(csrf())
                        .param("displayName", "  Анна П.  ")
                        .param("email", "anna.p@example.com"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("successMessage", "Профіль збережено."));
        verify(userService).updateUser(USER_ID, "Анна П.", "anna.p@example.com");
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Зайнята пошта показується біля поля")
    void update_EmailTaken_ShowsFieldError() throws Exception {
        when(userService.updateUser(any(), any(), any())).thenThrow(new EmailAlreadyTakenException("bob@example.com"));

        mockMvc.perform(post("/profile").with(csrf())
                        .param("displayName", "Анна")
                        .param("email", "bob@example.com"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrorCode("profileForm", "email", "EMAIL_ALREADY_TAKEN"))
                .andExpect(content().string(containsString("Ця електронна пошта вже використовується")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Порожнє ім'я не надсилається до сервісу")
    void update_Blank_ShowsValidationError() throws Exception {
        mockMvc.perform(post("/profile").with(csrf())
                        .param("displayName", " ")
                        .param("email", "anna@example.com"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("profileForm", "displayName"));
        verify(userService, never()).updateUser(any(), any(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Зміна пароля передає старий і новий пароль сервісу")
    void changePassword_Succeeds() throws Exception {
        mockMvc.perform(post("/profile/password").with(csrf())
                        .param("oldPassword", "old-password-123")
                        .param("newPassword", NEW_PASSWORD))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("successMessage", "Пароль змінено."));
        verify(userService).changePassword(USER_ID, "old-password-123", NEW_PASSWORD);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Неправильний поточний пароль показується біля поля, паролі не повертаються у формі")
    void changePassword_WrongOld_ShowsFieldError() throws Exception {
        doThrow(new InvalidOldPasswordException(USER_ID))
                .when(userService).changePassword(any(), any(), any());

        mockMvc.perform(post("/profile/password").with(csrf())
                        .param("oldPassword", "wrong-password-1")
                        .param("newPassword", NEW_PASSWORD))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrorCode("passwordForm", "oldPassword", "INVALID_OLD_PASSWORD"))
                .andExpect(content().string(containsString("Поточний пароль введено неправильно")))
                .andExpect(content().string(not(containsString("wrong-password-1"))))
                .andExpect(content().string(not(containsString(NEW_PASSWORD))));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Короткий новий пароль відхиляється без звернення до сервісу")
    void changePassword_TooShort_ShowsValidationError() throws Exception {
        mockMvc.perform(post("/profile/password").with(csrf())
                        .param("oldPassword", "old-password-123")
                        .param("newPassword", "short"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("passwordForm", "newPassword"));
        verify(userService, never()).changePassword(any(), any(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Видалення без підтвердження нічого не видаляє")
    void delete_WithoutConfirmation_DoesNothing() throws Exception {
        mockMvc.perform(post("/profile/delete").with(csrf()))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("errorMessage", "Підтвердіть видалення акаунта."));
        verify(userService, never()).deleteUser(any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Підтверджене видалення видаляє акаунт і завершує сесію")
    void delete_Confirmed_LogsOut() throws Exception {
        mockMvc.perform(post("/profile/delete").with(csrf()).param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?deleted"))
                .andExpect(unauthenticated());
        verify(userService).deleteUser(USER_ID);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Видалення без CSRF відхиляється")
    void delete_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(post("/profile/delete").param("confirmed", "true"))
                .andExpect(status().isForbidden());
        verify(userService, never()).deleteUser(any());
    }
}
