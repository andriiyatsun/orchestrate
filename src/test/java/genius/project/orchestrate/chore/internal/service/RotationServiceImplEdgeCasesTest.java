package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.exception.UnsupportedSwapTypeException;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.chore.internal.service.strategy.PermanentSwapStrategy;
import genius.project.orchestrate.chore.internal.service.strategy.SwapStrategy;
import genius.project.orchestrate.chore.internal.service.strategy.TemporarySwapStrategy;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RotationServiceImplEdgeCasesTest {

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final UUID USER_C = UUID.randomUUID();

    private RotationRepository rotationRepository;
    private Clock clock;
    private RotationServiceImpl service;

    @BeforeEach
    void setUp() {
        rotationRepository = mock(RotationRepository.class);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = newService(List.of(new PermanentSwapStrategy(), new TemporarySwapStrategy(clock)));
        when(rotationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("swap with a type that has no registered strategy fails with UNSUPPORTED_SWAP_TYPE")
    void swapWithoutStrategy() {
        RotationServiceImpl permanentOnly = newService(List.of(new PermanentSwapStrategy()));
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(USER_A, USER_B), 0, 1)));

        assertThatThrownBy(() -> permanentOnly.swap(CHORE_ID, USER_A, USER_B, SwapType.TEMPORARY, 3))
                .isInstanceOf(UnsupportedSwapTypeException.class)
                .extracting("errorCode").isEqualTo("UNSUPPORTED_SWAP_TYPE");
        verify(rotationRepository, never()).save(any());
    }

    @Test
    @DisplayName("removing a user who is not in the rotation fails and saves nothing")
    void removeUserNotInRotation() {
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(USER_A, USER_B), 0, 1)));

        assertThatThrownBy(() -> service.removeParticipant(CHORE_ID, USER_C))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("errorCode").isEqualTo("PARTICIPANT_NOT_FOUND");
        verify(rotationRepository, never()).save(any());
    }

    @Test
    @DisplayName("removing a user after the current one keeps the index and the cycle")
    void removeAfterCurrent() {
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(USER_A, USER_B, USER_C), 0, 4)));

        service.removeParticipant(CHORE_ID, USER_C);

        RotationSchedule saved = savedSchedule();
        assertThat(saved.baseOrder()).containsExactly(USER_A, USER_B);
        assertThat(saved.currentIndex()).isEqualTo(0);
        assertThat(saved.currentCycleNumber()).isEqualTo(4);
    }

    @Test
    @DisplayName("removing the current user at the end of the order wraps the index to zero and starts a new cycle")
    void removeCurrentAtEndWrapsIndex() {
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(USER_A, USER_B, USER_C), 2, 4)));

        service.removeParticipant(CHORE_ID, USER_C);

        RotationSchedule saved = savedSchedule();
        assertThat(saved.baseOrder()).containsExactly(USER_A, USER_B);
        assertThat(saved.currentIndex()).isEqualTo(0);
        assertThat(saved.currentCycleNumber()).isEqualTo(5);
        assertThat(saved.cycleStartedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("baseResponsibleAtCycle looks forward and backward from the current cycle")
    void baseResponsibleAtCycle() {
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(USER_A, USER_B, USER_C), 1, 5)));

        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 6)).contains(USER_C);
        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 5)).contains(USER_B);
        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 4)).contains(USER_A);
    }

    @Test
    @DisplayName("baseResponsibleAtCycle is empty for an empty rotation")
    void baseResponsibleAtCycleEmptyRotation() {
        when(rotationRepository.findByChoreId(CHORE_ID))
                .thenReturn(Optional.of(schedule(List.of(), 0, 1)));

        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 2)).isEmpty();
    }

    @Test
    @DisplayName("baseResponsibleAtCycle is empty when there is no rotation")
    void baseResponsibleAtCycleNoRotation() {
        when(rotationRepository.findByChoreId(CHORE_ID)).thenReturn(Optional.empty());

        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 2)).isEmpty();
    }

    private RotationServiceImpl newService(List<SwapStrategy> strategies) {
        return new RotationServiceImpl(rotationRepository, mock(ScheduledSwapRepository.class),
                mock(ChoreRepository.class), Clock.fixed(NOW, ZoneOffset.UTC), strategies,
                mock(UserClient.class), mock(ChoreHouseholdIndex.class));
    }

    private RotationSchedule savedSchedule() {
        ArgumentCaptor<RotationSchedule> captor = ArgumentCaptor.forClass(RotationSchedule.class);
        verify(rotationRepository).save(captor.capture());
        return captor.getValue();
    }

    private static RotationSchedule schedule(List<UUID> order, int index, int cycle) {
        return new RotationSchedule(CHORE_ID, order, index, cycle, NOW, null);
    }
}
