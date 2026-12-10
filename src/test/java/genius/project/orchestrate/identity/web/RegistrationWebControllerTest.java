package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.UserService;
import genius.project.orchestrate.user.dto.UserResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(RegistrationWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class RegistrationWebControllerTest {

    private static final String PASSWORD = "correct-horse-battery-7";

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
    }

    @Test
    @DisplayName("GET /register доступна без входу й показує форму з токеном CSRF у спільному шаблоні")
    void showForm_IsPublic() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name(RegistrationWebController.REGISTER_VIEW))
                .andExpect(content().string(containsString("action=\"/register\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("name=\"displayName\"")))
                .andExpect(content().string(containsString("name=\"email\"")))
                .andExpect(content().string(containsString("name=\"password\"")))
                .andExpect(content().string(containsString("site-header")))
                .andExpect(content().string(containsString("href=\"/login\"")));
    }

    @Test
    @DisplayName("форма показує індикатор виконаних умов пароля з усіма чотирма умовами")
    void showForm_ShowsPasswordRules() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-password-rules=\"password\"")))
                .andExpect(content().string(containsString("data-rule=\"length\"")))
                .andExpect(content().string(containsString("data-rule=\"letter\"")))
                .andExpect(content().string(containsString("data-rule=\"digit\"")))
                .andExpect(content().string(containsString("data-rule=\"special\"")))
                .andExpect(content().string(containsString("Від 8 до 64 символів")))
                .andExpect(content().string(containsString("maxlength=\"64\"")));
    }

    @Test
    @DisplayName("пароль без спеціального символу відхиляється")
    void register_PasswordWithoutSpecial_IsRejected() throws Exception {
        mockMvc.perform(form("Анна", "anna@example.com", "password2026"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "password"));
        verify(userService, never()).createUser(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("успішна реєстрація перенаправляє на вхід із повідомленням")
    void register_Valid_RedirectsToLogin() throws Exception {
        when(userService.createUser("Анна", "anna@example.com", PASSWORD))
                .thenReturn(new UserResponse(UUID.randomUUID(), "Анна", "anna@example.com", Instant.now()));

        mockMvc.perform(form("  Анна ", "anna@example.com", PASSWORD))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/login?registered"));
        verify(userService).createUser("Анна", "anna@example.com", PASSWORD);
    }

    @Test
    @DisplayName("невалідні поля повертають форму з помилками біля полів, пароль не повертається в сторінку")
    void register_Invalid_ReRendersWithErrors() throws Exception {
        mockMvc.perform(form("", "not-an-email", "short-pass"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "displayName", "email", "password"))
                .andExpect(content().string(containsString("Ім’я є обов’язковим")))
                .andExpect(content().string(containsString("Введіть коректну електронну пошту")))
                .andExpect(content().string(containsString("Пароль має містити від 8 до 64 символів, літеру, цифру та спеціальний символ")))
                .andExpect(content().string(containsString("value=\"not-an-email\"")))
                .andExpect(content().string(not(containsString("short-pass"))));
        verify(userService, never()).createUser(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("зайнята пошта показується як помилка поля email")
    void register_EmailTaken_ShowsFieldError() throws Exception {
        when(userService.createUser(any(), any(), any()))
                .thenThrow(new BusinessRuleViolationException("EMAIL_ALREADY_TAKEN", "taken"));

        mockMvc.perform(form("Анна", "anna@example.com", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrorCode("form", "email", "EMAIL_ALREADY_TAKEN"))
                .andExpect(content().string(containsString("Ця електронна пошта вже використовується")));
    }

    @Test
    @DisplayName("POST /register без CSRF відхиляється")
    void register_WithoutCsrf_IsForbidden() throws Exception {
        mockMvc.perform(post("/register")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("displayName", "Анна")
                        .param("email", "anna@example.com")
                        .param("password", PASSWORD))
                .andExpect(status().isForbidden());
        verify(userService, never()).createUser(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("сторінка входу веде на реєстрацію і після неї показує повідомлення")
    void loginPage_LinksToRegistration() throws Exception {
        mockMvc.perform(get("/login").param("registered", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/register\"")))
                .andExpect(content().string(containsString("Акаунт створено")));
    }

    private static MockHttpServletRequestBuilder form(String displayName, String email, String password) {
        return post("/register").with(csrf())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("displayName", displayName)
                .param("email", email)
                .param("password", password);
    }
}
