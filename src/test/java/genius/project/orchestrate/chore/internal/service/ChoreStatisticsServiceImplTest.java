package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.chore.internal.domain.Chore;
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

    private static Chore chore(Instant createdAt) {
        return new Chore(UUID.randomUUID(), HOUSEHOLD_ID, "Посуд", null, 7, false, ChoreDifficulty.MEDIUM, createdAt);
    }
}
