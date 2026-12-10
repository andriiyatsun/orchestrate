package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChoreParticipantServiceImplClientTest {

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final UUID USER_C = UUID.randomUUID();

    private ChoreRepository choreRepository;
    private ChoreParticipantRepository participantRepository;
    private ChoreCompletionRepository completionRepository;
    private ScheduledSwapRepository scheduledSwapRepository;
    private RotationService rotationService;
    private ChoreHouseholdIndex householdIndex;
    private ChoreParticipantServiceImpl service;

    @BeforeEach
    void setUp() {
        choreRepository = mock(ChoreRepository.class);
        participantRepository = mock(ChoreParticipantRepository.class);
        completionRepository = mock(ChoreCompletionRepository.class);
        scheduledSwapRepository = mock(ScheduledSwapRepository.class);
        rotationService = mock(RotationService.class);
        householdIndex = mock(ChoreHouseholdIndex.class);
        service = new ChoreParticipantServiceImpl(choreRepository, participantRepository, completionRepository,
                scheduledSwapRepository, rotationService, mock(HouseholdClient.class),
                mock(CurrentUserProvider.class), Clock.fixed(NOW, ZoneOffset.UTC), mock(UserClient.class),
                householdIndex);
    }

    @Test
    @DisplayName("a scheduled swap involving the sender counts")
    void swapInvolvingSender() {
        givenSwapBetweenAAndB();

        assertThat(service.hasScheduledSwapInvolving(CHORE_ID, 2, Set.of(USER_A))).isTrue();
    }

    @Test
    @DisplayName("a scheduled swap involving the receiver counts")
    void swapInvolvingReceiver() {
        givenSwapBetweenAAndB();

        assertThat(service.hasScheduledSwapInvolving(CHORE_ID, 2, Set.of(USER_B))).isTrue();
    }

    @Test
    @DisplayName("a scheduled swap between other users does not count")
    void swapInvolvingOthers() {
        givenSwapBetweenAAndB();

        assertThat(service.hasScheduledSwapInvolving(CHORE_ID, 2, Set.of(USER_C))).isFalse();
    }

    @Test
    @DisplayName("no scheduled swaps in the cycle: nothing is involved")
    void noScheduledSwaps() {
        when(scheduledSwapRepository.findByChoreIdAndCycleNumber(CHORE_ID, 2)).thenReturn(List.of());

        assertThat(service.hasScheduledSwapInvolving(CHORE_ID, 2, Set.of(USER_A))).isFalse();
    }

    @Test
    @DisplayName("pending completion in the current cycle is reported")
    void pendingCompletionPresent() {
        givenChoreAndSchedule(7);
        when(completionRepository.existsPendingForCycle(CHORE_ID, 7)).thenReturn(true);

        assertThat(service.hasPendingCompletionInCurrentCycle(CHORE_ID)).isTrue();
    }

    @Test
    @DisplayName("no pending completion in the current cycle is reported as false")
    void pendingCompletionAbsent() {
        givenChoreAndSchedule(7);
        when(completionRepository.existsPendingForCycle(CHORE_ID, 7)).thenReturn(false);

        assertThat(service.hasPendingCompletionInCurrentCycle(CHORE_ID)).isFalse();
    }

    @Test
    @DisplayName("no rotation schedule means no pending completion")
    void pendingCompletionWithoutSchedule() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.empty());

        assertThat(service.hasPendingCompletionInCurrentCycle(CHORE_ID)).isFalse();
    }

    @Test
    @DisplayName("currentResponsible delegates to the rotation")
    void currentResponsible() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(rotationService.currentResponsible(CHORE_ID)).thenReturn(Optional.of(USER_A));

        assertThat(service.currentResponsible(CHORE_ID)).contains(USER_A);
    }

    @Test
    @DisplayName("baseResponsibleAtCycle returns the user from the rotation")
    void baseResponsibleAtCyclePresent() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(rotationService.baseResponsibleAtCycle(CHORE_ID, 3)).thenReturn(Optional.of(USER_B));

        assertThat(service.baseResponsibleAtCycle(CHORE_ID, 3)).isEqualTo(USER_B);
    }

    @Test
    @DisplayName("baseResponsibleAtCycle without a rotation fails with ROTATIONSCHEDULE_NOT_FOUND")
    void baseResponsibleAtCycleAbsent() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(rotationService.baseResponsibleAtCycle(CHORE_ID, 3)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.baseResponsibleAtCycle(CHORE_ID, 3))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("errorCode").isEqualTo("ROTATIONSCHEDULE_NOT_FOUND");
    }

    @Test
    @DisplayName("removeFormerMember removes the participant and updates the rotation")
    void removeFormerMember() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(participantRepository.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(true);

        service.removeFormerMember(CHORE_ID, USER_A);

        verify(participantRepository).deleteByChoreIdAndUserId(CHORE_ID, USER_A);
        verify(rotationService).removeParticipant(CHORE_ID, USER_A);
    }

    @Test
    @DisplayName("removeFormerMember for a user who is not a participant fails and changes nothing")
    void removeFormerMemberNotParticipant() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(participantRepository.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(false);

        assertThatThrownBy(() -> service.removeFormerMember(CHORE_ID, USER_A))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(participantRepository, never()).deleteByChoreIdAndUserId(any(), any());
        verify(rotationService, never()).removeParticipant(any(), any());
    }

    @Test
    @DisplayName("removeFormerMember for an unknown chore fails with CHORE_NOT_FOUND")
    void removeFormerMemberUnknownChore() {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.removeFormerMember(CHORE_ID, USER_A))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");
    }

    @Test
    @DisplayName("householdIdOf delegates to the household index")
    void householdIdOf() {
        when(householdIndex.householdIdOf(CHORE_ID)).thenReturn(Optional.of(HOUSEHOLD_ID));

        assertThat(service.householdIdOf(CHORE_ID)).contains(HOUSEHOLD_ID);
    }

    private void givenSwapBetweenAAndB() {
        when(scheduledSwapRepository.findByChoreIdAndCycleNumber(CHORE_ID, 2)).thenReturn(List.of(
                new ScheduledSwap(UUID.randomUUID(), CHORE_ID, USER_A, USER_B, 2, NOW)));
    }

    private void givenChoreAndSchedule(int cycleNumber) {
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
        when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(new RotationScheduleResponse(
                CHORE_ID, List.of(new UserSummary(USER_A, null)), new UserSummary(USER_A, null),
                cycleNumber, NOW)));
    }

    private static Chore chore() {
        return new Chore(CHORE_ID, HOUSEHOLD_ID, "Dishes", null, 7, false, ChoreDifficulty.MEDIUM, NOW);
    }
}
