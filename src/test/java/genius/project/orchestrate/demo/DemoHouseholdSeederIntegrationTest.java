package genius.project.orchestrate.demo;

import genius.project.orchestrate.chore.ChoreOverviewService;
import genius.project.orchestrate.chore.ChoreStatisticsService;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview;
import genius.project.orchestrate.support.IntegrationTest;
import genius.project.orchestrate.support.SecurityContexts;
import genius.project.orchestrate.user.PasswordPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class DemoHouseholdSeederIntegrationTest {

    private static final String PASSWORD = "Demo-pass-2026!";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Autowired
    private ChoreStatisticsService statisticsService;

    @Autowired
    private ChoreOverviewService overviewService;

    private DemoHouseholdSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new DemoHouseholdSeeder(jdbc, transactionTemplate, passwordEncoder, clock, PASSWORD);
    }

    @AfterEach
    void tearDown() {
        SecurityContexts.signOut();
    }

    @Test
    @DisplayName("демо-дім створюється один раз: повторний запуск нічого не дублює")
    void seed_IsIdempotent() {
        assertThat(seeder.seed()).isTrue();
        int completions = count("SELECT COUNT(*) FROM chore_completions");

        assertThat(seeder.seed()).isFalse();

        assertThat(count("SELECT COUNT(*) FROM households WHERE id = ?", DemoHouseholdSeeder.HOUSEHOLD_ID)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM memberships WHERE household_id = ?", DemoHouseholdSeeder.HOUSEHOLD_ID))
                .isEqualTo(DemoHouseholdSeeder.USERS.size());
        assertThat(count("SELECT COUNT(*) FROM chore_completions")).isEqualTo(completions);
    }

    @Test
    @DisplayName("демо-акаунти входять паролем, що відповідає новій політиці")
    void seed_UsersHaveValidPassword() {
        seeder.seed();

        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class,
                "demo.olena@orchestrate.test");
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        assertThat(PasswordPolicy.isSatisfiedBy(PASSWORD)).isTrue();
    }

    @Test
    @DisplayName("статистика за весь час показує багато виконань і всіх мешканців")
    void seed_GivesRichStatistics() {
        seeder.seed();
        UUID olena = DemoHouseholdSeeder.USERS.getFirst().id();
        SecurityContexts.signInAsMember(olena, DemoHouseholdSeeder.HOUSEHOLD_ID);

        ChoreStatisticsDto statistics = statisticsService.allTimeStatistics(DemoHouseholdSeeder.HOUSEHOLD_ID,
                clock.instant());

        assertThat(statistics.members()).hasSize(DemoHouseholdSeeder.USERS.size());
        assertThat(statistics.members().stream().mapToLong(ChoreStatisticsDto.MemberStatistics::totalCount).sum())
                .isGreaterThan(300);
        assertThat(statistics.members()).allSatisfy(member -> assertThat(member.participations()).isPositive());
    }

    @Test
    @DisplayName("головна сторінка власниці має черги, своє виконання на підтвердженні та пропозиції мешканців")
    void seed_FillsOwnerDashboard() {
        seeder.seed();
        UUID olena = DemoHouseholdSeeder.USERS.getFirst().id();
        SecurityContexts.signInAsMember(olena, DemoHouseholdSeeder.HOUSEHOLD_ID);

        HouseholdChoresOverview overview = overviewService.overviewForCurrentUser(
                List.of(DemoHouseholdSeeder.HOUSEHOLD_ID)).get(DemoHouseholdSeeder.HOUSEHOLD_ID);

        assertThat(overview.myChores()).hasSizeGreaterThan(5);
        assertThat(overview.awaitingConfirmation()).extracting(HouseholdChoresOverview.AwaitingConfirmation::choreName)
                .contains("Прибрати ванну кімнату");
        assertThat(overview.upcomingTurns()).anySatisfy(turn -> assertThat(turn.now()).isTrue());
        assertThat(count("SELECT COUNT(*) FROM chore_proposals WHERE status = 'PENDING'")).isEqualTo(2);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
