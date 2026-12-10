package genius.project.orchestrate.notification.web;

import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.notification.InboxNotification;
import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.notification.NotificationType;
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
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(NotificationWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class})
class NotificationWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID NOTIFICATION_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private NotificationInbox inbox;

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
    @WithUserPrincipal
    @DisplayName("сторінка показує сповіщення з коментарем і лічильник непрочитаних у шапці")
    void list_ShowsNotificationsAndBadge() throws Exception {
        when(inbox.recent(USER_ID, NotificationWebController.LIMIT)).thenReturn(List.of(new InboxNotification(
                NOTIFICATION_ID, HOUSEHOLD_ID, NotificationType.COMPLETION_REJECTED,
                "Потрібно переробити: Посуд", "Богдан: «Лишилася сковорідка»",
                "/households/" + HOUSEHOLD_ID + "/chores/1", Instant.parse("2026-12-10T16:24:00Z"), false)));
        when(inbox.unreadCount(USER_ID)).thenReturn(3L);

        mockMvc.perform(get("/notifications"))
                .andExpect(status().isOk())
                .andExpect(view().name(NotificationWebController.LIST_VIEW))
                .andExpect(content().string(containsString("Потрібно переробити: Посуд")))
                .andExpect(content().string(containsString("Богдан: «Лишилася сковорідка»")))
                .andExpect(content().string(containsString("href=\"/notifications/" + NOTIFICATION_ID + "\"")))
                .andExpect(content().string(containsString("class=\"notification-count\">3</span>")))
                .andExpect(content().string(containsString("Позначити всі прочитаними")));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("порожній список показує заглушку без лічильника")
    void list_Empty_ShowsPlaceholder() throws Exception {
        when(inbox.recent(USER_ID, NotificationWebController.LIMIT)).thenReturn(List.of());

        mockMvc.perform(get("/notifications"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Сповіщень немає")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("notification-count\">"))));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("відкриття сповіщення позначає його прочитаним і веде за посиланням")
    void open_RedirectsToLink() throws Exception {
        when(inbox.open(USER_ID, NOTIFICATION_ID)).thenReturn(Optional.of("/households/" + HOUSEHOLD_ID + "/board"));

        mockMvc.perform(get("/notifications/{id}", NOTIFICATION_ID))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/households/" + HOUSEHOLD_ID + "/board"));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("чуже або зовнішнє посилання не відкривається")
    void open_ExternalLink_RedirectsToList() throws Exception {
        when(inbox.open(USER_ID, NOTIFICATION_ID)).thenReturn(Optional.of("//evil.example.com"));

        mockMvc.perform(get("/notifications/{id}", NOTIFICATION_ID))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/notifications"));
    }

    @Test
    @WithUserPrincipal
    @DisplayName("усі сповіщення можна позначити прочитаними")
    void readAll_MarksAndRedirects() throws Exception {
        mockMvc.perform(post("/notifications/read-all").with(csrf()))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/notifications"));

        verify(inbox).markAllRead(USER_ID);
    }

    @Test
    @DisplayName("без входу сторінка сповіщень недоступна")
    void anonymous_IsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/notifications"))
                .andExpect(status().is3xxRedirection());
    }
}
