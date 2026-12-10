package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview;
import genius.project.orchestrate.chore.dto.HouseholdChoresOverview.UpcomingTurn;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class ChoreOverviewServiceImplTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OLEH = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    private final ChoreRepository choreRepository = mock(ChoreRepository.class);
    private final RotationRepository rotationRepository = mock(RotationRepository.class);
    private final ScheduledSwapRepository swapRepository = mock(ScheduledSwapRepository.class);
    private final ChoreCompletionRepository completionRepository = mock(ChoreCompletionRepository.class);
    private final HouseholdClient householdClient = mock(HouseholdClient.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);

    private final ChoreOverviewServiceImpl service = new ChoreOverviewServiceImpl(choreRepository,
            rotationRepository, swapRepository, completionRepository, householdClient, currentUserProvider,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final Chore dishes = chore("Посуд", 1);
    private final Chore trash = chore("Сміття", 3);
    private final Chore windows = chore("Вікна", 30);

    @BeforeEach
    void setUp() {
        when(currentUserProvider.getUserId()).thenReturn(ME);
        when(householdClient.isMember(HOUSEHOLD_ID, ME)).thenReturn(true);
        when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                withParticipants(dishes, ME, ANNA),
                withParticipants(trash, ANNA, OLEH, ME),
                withParticipants(windows, ANNA, OLEH)));
        when(rotationRepository.findAllByChoreIds(any())).thenReturn(List.of(
                new RotationSchedule(dishes.id(), List.of(ME, ANNA), 0, 5, NOW.minus(2, ChronoUnit.HOURS), 1L),
                new RotationSchedule(trash.id(), List.of(ANNA, OLEH, ME), 0, 2, NOW.minus(1, ChronoUnit.DAYS), 1L),
                new RotationSchedule(windows.id(), List.of(ANNA, OLEH), 1, 1, NOW, 1L)));
        when(swapRepository.findByChoreIds(any())).thenReturn(List.of());
        when(completionRepository.findPendingByChoreIds(any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("огляд містить лише мої обов'язки, позицію в черзі та очікувану дату")
    void overview_ComputesMyChoresAndUpcomingTurns() {
        HouseholdChoresOverview overview = service.overviewForCurrentUser(List.of(HOUSEHOLD_ID)).get(HOUSEHOLD_ID);

        assertThat(overview.myChores()).extracting(HouseholdChoresOverview.MyChore::name)
                .containsExactly("Посуд", "Сміття");
        assertThat(overview.myChores().getFirst().myTurnNow()).isTrue();
        assertThat(overview.upcomingTurns()).containsExactly(
                new UpcomingTurn(dishes.id(), "Посуд", 0, 2, NOW),
                new UpcomingTurn(trash.id(), "Сміття", 2, 3, NOW.minus(1, ChronoUnit.DAYS).plus(6, ChronoUnit.DAYS)));
    }

    @Test
    @DisplayName("тимчасовий обмін на майбутній цикл зсуває мою чергу")
    void overview_AppliesScheduledSwaps() {
        when(swapRepository.findByChoreIds(any())).thenReturn(List.of(
                new ScheduledSwap(UUID.randomUUID(), trash.id(), OLEH, ME, 3, NOW)));

        UpcomingTurn turn = service.overviewForCurrentUser(List.of(HOUSEHOLD_ID)).get(HOUSEHOLD_ID)
                .upcomingTurns().stream().filter(t -> t.choreId().equals(trash.id())).findFirst().orElseThrow();

        assertThat(turn.position()).isEqualTo(1);
        assertThat(turn.expectedAt()).isEqualTo(NOW.minus(1, ChronoUnit.DAYS).plus(3, ChronoUnit.DAYS));
    }

    @Test
    @DisplayName("на підтвердженні показуються лише мої виконання")
    void overview_ListsOnlyMyPendingCompletions() {
        when(completionRepository.findPendingByChoreIds(any())).thenReturn(List.of(
                pending(dishes, ME, NOW.minus(1, ChronoUnit.HOURS)),
                pending(windows, ANNA, NOW)));

        HouseholdChoresOverview overview = service.overviewForCurrentUser(List.of(HOUSEHOLD_ID)).get(HOUSEHOLD_ID);

        assertThat(overview.awaitingConfirmation()).singleElement()
                .satisfies(item -> assertThat(item.choreName()).isEqualTo("Посуд"));
    }

    @Test
    @DisplayName("дім, де користувач не мешкає, не потрапляє в огляд")
    void overview_SkipsForeignHouseholds() {
        UUID foreign = UUID.randomUUID();

        Map<UUID, HouseholdChoresOverview> overviews = service.overviewForCurrentUser(List.of(foreign));

        assertThat(overviews).isEmpty();
        verify(choreRepository, never()).findAllWithParticipants(foreign);
    }

    private static Chore chore(String name, int recurrenceDays) {
        return new Chore(UUID.randomUUID(), HOUSEHOLD_ID, name, null, recurrenceDays, true,
                ChoreDifficulty.MEDIUM, NOW.minus(30, ChronoUnit.DAYS));
    }

    private static ChoreWithParticipants withParticipants(Chore chore, UUID... users) {
        return new ChoreWithParticipants(chore, java.util.Arrays.stream(users)
                .map(user -> new ChoreParticipant(chore.id(), user, NOW, false)).toList());
    }

    private static ChoreCompletion pending(Chore chore, UUID user, Instant at) {
        return new ChoreCompletion(UUID.randomUUID(), chore.id(), user, at, ConfirmationStatus.PENDING,
                null, null, 1, 0L, null);
    }
}
