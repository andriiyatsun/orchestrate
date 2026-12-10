package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.ChoreCount;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.MemberStatistics;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository.CompletionCount;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChoreStatisticsServiceImplTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant TO = Instant.parse("2026-12-10T22:00:00Z");
    private static final Instant FROM = Instant.parse("2026-11-30T22:00:00Z");

    @Mock
    private ChoreCompletionRepository completionRepository;

    @Mock
    private ChoreRepository choreRepository;

    @Mock
    private HouseholdClient householdClient;

    @Mock
    private UserClient userClient;

    @InjectMocks
    private ChoreStatisticsServiceImpl service;

    @BeforeEach
    void setUp() {
        when(householdClient.memberIdsOf(HOUSEHOLD_ID)).thenReturn(List.of(ANNA));
        when(userClient.displayNamesOf(any())).thenReturn(Map.of(ANNA, "Анна"));
        when(completionRepository.countByHouseholdAndPeriod(any(), any(), any())).thenReturn(List.of());
        when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of());
    }

    @Test
    @DisplayName("участь, навантаження і залученість рахуються з урахуванням складності")
    void statistics_ComputesParticipationAndEngagement() {
        UUID bohdan = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Chore dishes = chore("Посуд", ChoreDifficulty.EASY);
        Chore windows = chore("Вікна", ChoreDifficulty.HARD);
        when(householdClient.memberIdsOf(HOUSEHOLD_ID)).thenReturn(List.of(ANNA, bohdan));
        when(userClient.displayNamesOf(any())).thenReturn(Map.of(ANNA, "Анна", bohdan, "Богдан"));
        when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                new ChoreWithParticipants(dishes, List.of(participant(dishes, ANNA), participant(dishes, bohdan))),
                new ChoreWithParticipants(windows, List.of(participant(windows, ANNA)))));
        when(completionRepository.countByHouseholdAndPeriod(HOUSEHOLD_ID, FROM, TO)).thenReturn(List.of(
                new CompletionCount(ANNA, windows.id(), 2),
                new CompletionCount(ANNA, dishes.id(), 1),
                new CompletionCount(bohdan, dishes.id(), 3)));

        ChoreStatisticsDto result = service.statistics(HOUSEHOLD_ID, FROM, TO);

        MemberStatistics anna = member(result, ANNA);
        assertThat(anna.participations()).isEqualTo(2);
        assertThat(anna.assignedLoad()).isEqualTo(4);
        assertThat(anna.totalCount()).isEqualTo(3);
        assertThat(anna.loadPoints()).isEqualTo(7);
        assertThat(anna.engagementPercent()).isEqualTo(70);
        assertThat(anna.byChore()).extracting(ChoreCount::difficulty)
                .containsExactlyInAnyOrder(ChoreDifficulty.EASY, ChoreDifficulty.HARD);

        MemberStatistics other = member(result, bohdan);
        assertThat(other.participations()).isEqualTo(1);
        assertThat(other.assignedLoad()).isEqualTo(1);
        assertThat(other.loadPoints()).isEqualTo(3);
        assertThat(other.engagementPercent()).isEqualTo(30);
    }

    @Test
    @DisplayName("без виконань залученість нульова, а участь усе одно рахується")
    void statistics_WithoutCompletions_HasZeroEngagement() {
        Chore dishes = chore("Посуд", ChoreDifficulty.MEDIUM);
        when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                new ChoreWithParticipants(dishes, List.of(participant(dishes, ANNA)))));

        MemberStatistics anna = member(service.statistics(HOUSEHOLD_ID, FROM, TO), ANNA);

        assertThat(anna.participations()).isEqualTo(1);
        assertThat(anna.assignedLoad()).isEqualTo(2);
        assertThat(anna.engagementPercent()).isZero();
    }

    @Test
    @DisplayName("за весь час період починається з першого створеного обов'язку")
    void allTime_StartsAtFirstChore() {
        Instant first = Instant.parse("2026-02-01T09:00:00Z");
        when(choreRepository.findAllByHouseholdId(HOUSEHOLD_ID)).thenReturn(List.of(
                chore(Instant.parse("2026-05-01T09:00:00Z")),
                chore(first)));

        ChoreStatisticsDto result = service.allTimeStatistics(HOUSEHOLD_ID, TO);

        assertThat(result.from()).isEqualTo(first);
        assertThat(result.to()).isEqualTo(TO);
        verify(completionRepository).countByHouseholdAndPeriod(HOUSEHOLD_ID, first, TO);
    }

    @Test
    @DisplayName("дім без обов'язків дає коректний період в один день")
    void allTime_WithoutChores_UsesOneDay() {
        when(choreRepository.findAllByHouseholdId(HOUSEHOLD_ID)).thenReturn(List.of());

        ChoreStatisticsDto result = service.allTimeStatistics(HOUSEHOLD_ID, TO);

        assertThat(result.from()).isEqualTo(Instant.parse("2026-12-09T22:00:00Z"));
        assertThat(result.members()).hasSize(1);
    }

    private static Chore chore(String name, ChoreDifficulty difficulty) {
        return new Chore(UUID.randomUUID(), HOUSEHOLD_ID, name, null, 7, false, difficulty, FROM);
    }

    private static ChoreParticipant participant(Chore chore, UUID userId) {
        return new ChoreParticipant(chore.id(), userId, FROM, false);
    }

    private static MemberStatistics member(ChoreStatisticsDto statistics, UUID userId) {
        return statistics.members().stream()
                .filter(member -> member.user().id().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    private static Chore chore(Instant createdAt) {
        return new Chore(UUID.randomUUID(), HOUSEHOLD_ID, "Посуд", null, 7, false, ChoreDifficulty.MEDIUM, createdAt);
    }
}
