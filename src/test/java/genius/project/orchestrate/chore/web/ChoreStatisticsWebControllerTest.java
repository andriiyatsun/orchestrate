package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreStatisticsService;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorAdvice;
import genius.project.orchestrate.common.web.WebViewConfiguration;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.identity.JwtValidatorService;
import genius.project.orchestrate.identity.WithUserPrincipal;
import genius.project.orchestrate.identity.internal.SecurityWebMvcTestConfiguration;
import genius.project.orchestrate.user.UserSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ChoreStatisticsWebController.class)
@Import({SecurityWebMvcTestConfiguration.class, WebViewConfiguration.class, WebErrorAdvice.class,
        HouseholdAccess.class, ChoreStatisticsWebControllerTest.FixedClock.class})
class ChoreStatisticsWebControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CHORE_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private ChoreStatisticsService choreStatisticsService;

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
        when(householdService.isMember(HOUSEHOLD_ID, USER_ID)).thenReturn(true);
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Без параметрів показує поточний місяць за київським часом і мешканців за кількістю виконань")
    void defaultPeriod_IsCurrentMonth() throws Exception {
        when(choreStatisticsService.statistics(eq(HOUSEHOLD_ID), any(), any())).thenReturn(new ChoreStatisticsDto(
                Instant.parse("2026-11-30T22:00:00Z"), Instant.parse("2026-12-06T22:00:00Z"), List.of(
                member(OTHER_ID, "Богдан", 1),
                member(USER_ID, "Анна", 3))));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(view().name(ChoreStatisticsWebController.STATISTICS_VIEW))
                .andExpect(content().string(containsString("value=\"2026-12-01\"")))
                .andExpect(content().string(containsString("value=\"2026-12-06\"")))
                .andExpect(content().string(containsString("Посуд: 3")))
                .andExpect(content().string(containsString("<strong>4</strong>")));

        verify(choreStatisticsService).statistics(HOUSEHOLD_ID,
                Instant.parse("2026-11-30T22:00:00Z"), Instant.parse("2026-12-06T22:00:00Z"));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Таблиця показує участь, навантаження, бали та залученість мешканця")
    void table_ShowsEngagementColumns() throws Exception {
        when(choreStatisticsService.statistics(eq(HOUSEHOLD_ID), any(), any())).thenReturn(new ChoreStatisticsDto(
                Instant.now(), Instant.now(), List.of(new ChoreStatisticsDto.MemberStatistics(
                        new UserSummary(USER_ID, "Анна"), 4,
                        List.of(new ChoreStatisticsDto.ChoreCount(CHORE_ID, "Вікна", 4, ChoreDifficulty.HARD)),
                        3, 7, 12, 63))));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Обов’язків")))
                .andExpect(content().string(containsString("Навантаження")))
                .andExpect(content().string(containsString("Залученість")))
                .andExpect(content().string(containsString(">7</span>")))
                .andExpect(content().string(containsString("63%")))
                .andExpect(content().string(containsString("difficulty-hard")))
                .andExpect(content().string(containsString("Бали з урахуванням складності")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Обраний період включає останній день")
    void customPeriod_IncludesLastDay() throws Exception {
        when(choreStatisticsService.statistics(eq(HOUSEHOLD_ID), any(), any()))
                .thenReturn(new ChoreStatisticsDto(Instant.now(), Instant.now(), List.of()));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID)
                        .param("from", "2026-10-01")
                        .param("to", "2026-10-31"))
                .andExpect(status().isOk());

        verify(choreStatisticsService).statistics(HOUSEHOLD_ID,
                Instant.parse("2026-09-30T21:00:00Z"), Instant.parse("2026-10-31T22:00:00Z"));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Початок пізніше за кінець показує українську помилку на тій самій сторінці")
    void invalidPeriod_ShowsError() throws Exception {
        when(choreStatisticsService.statistics(eq(HOUSEHOLD_ID), any(), any()))
                .thenThrow(new ValidationException("INVALID_PERIOD", "invalid"));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID)
                        .param("from", "2026-10-31")
                        .param("to", "2026-10-01"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Початок періоду має бути раніше за кінець.")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Кнопка «За весь час» показує статистику від першого обов'язку дому до сьогодні")
    void allTime_UsesWholeHistory() throws Exception {
        when(choreStatisticsService.allTimeStatistics(eq(HOUSEHOLD_ID), any())).thenReturn(new ChoreStatisticsDto(
                Instant.parse("2026-03-14T08:00:00Z"), Instant.parse("2026-12-06T22:00:00Z"), List.of(
                member(USER_ID, "Анна", 42))));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID).param("period", "all"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("За весь час")))
                .andExpect(content().string(containsString("Усього зараховано виконань за весь час")))
                .andExpect(content().string(containsString("value=\"2026-03-14\"")))
                .andExpect(content().string(containsString("value=\"2026-12-06\"")))
                .andExpect(content().string(containsString("<strong>42</strong>")));

        verify(choreStatisticsService).allTimeStatistics(HOUSEHOLD_ID, Instant.parse("2026-12-06T22:00:00Z"));
        verify(choreStatisticsService, never()).statistics(any(), any(), any());
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000001")
    @DisplayName("Звичайний період показує кнопку «За весь час» неактивною")
    void defaultPeriod_ShowsAllTimeChip() throws Exception {
        when(choreStatisticsService.statistics(eq(HOUSEHOLD_ID), any(), any()))
                .thenReturn(new ChoreStatisticsDto(Instant.now(), Instant.now(), List.of()));

        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("period=all")))
                .andExpect(content().string(containsString("Усього зараховано виконань за період")));
    }

    @Test
    @WithUserPrincipal(id = "00000000-0000-0000-0000-000000000003")
    @DisplayName("Не-мешканець дому статистики не бачить")
    void outsider_IsForbidden() throws Exception {
        mockMvc.perform(get("/households/{h}/statistics", HOUSEHOLD_ID))
                .andExpect(status().isForbidden());
        verifyNoInteractions(choreStatisticsService);
    }

    private static ChoreStatisticsDto.MemberStatistics member(UUID id, String name, long count) {
        return new ChoreStatisticsDto.MemberStatistics(new UserSummary(id, name), count,
                List.of(new ChoreStatisticsDto.ChoreCount(CHORE_ID, "Посуд", count, ChoreDifficulty.MEDIUM)),
                1, 2, count * 2, 50);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
        }
    }
}
