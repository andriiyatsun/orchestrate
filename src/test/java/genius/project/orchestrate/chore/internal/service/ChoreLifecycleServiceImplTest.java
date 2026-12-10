package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.ChoreResponse;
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
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChoreLifecycleServiceImplTest {

    @Mock
    private ChoreRepository choreRepository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private RotationRepository rotationRepository;

    @Mock
    private ScheduledSwapRepository scheduledSwapRepository;

    @Mock
    private ChoreCompletionRepository completionRepository;

    @Mock
    private UserClient userClient;

    @org.mockito.Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ChoreHouseholdIndex householdIndex;

    @InjectMocks
    private ChoreLifecycleServiceImpl service;

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    @DisplayName("saves chore with correct fields and returns response with needsAttention=true")
    void savesChoreAndReturns() {
        when(currentUserProvider.getUserId()).thenReturn(USER_ID);
        Chore saved = chore(CHORE_ID, HOUSEHOLD_ID);
        when(choreRepository.save(any())).thenReturn(saved);

        ChoreResponse result = service.createChore(HOUSEHOLD_ID, "Dishes", "Wash dishes", 3, true, ChoreDifficulty.MEDIUM);

        ArgumentCaptor<Chore> captor = ArgumentCaptor.forClass(Chore.class);
        verify(choreRepository).save(captor.capture());
        assertThat(captor.getValue().householdId()).isEqualTo(HOUSEHOLD_ID);
        assertThat(captor.getValue().name()).isEqualTo("Dishes");
        assertThat(captor.getValue().recurrenceDays()).isEqualTo(3);
        assertThat(captor.getValue().requiresConfirmation()).isTrue();

        assertThat(result.id()).isEqualTo(CHORE_ID);
        assertThat(result.needsAttention()).isTrue();
    }

    @Test
    @DisplayName("createChore без складності зберігає середню складність")
    void createChore_WithoutDifficulty_UsesMedium() {
        when(currentUserProvider.getUserId()).thenReturn(USER_ID);
        when(choreRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ChoreResponse result = service.createChore(HOUSEHOLD_ID, "Dishes", null, 3, false, null);

        assertThat(result.difficulty()).isEqualTo(ChoreDifficulty.MEDIUM);
    }

    @Test
    @DisplayName("createChore зберігає вказану складність")
    void createChore_WithHardDifficulty_StoresIt() {
        when(currentUserProvider.getUserId()).thenReturn(USER_ID);
        when(choreRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.createChore(HOUSEHOLD_ID, "Генеральне прибирання", null, 30, true, ChoreDifficulty.HARD);

        ArgumentCaptor<Chore> captor = ArgumentCaptor.forClass(Chore.class);
        verify(choreRepository).save(captor.capture());
        assertThat(captor.getValue().difficulty()).isEqualTo(ChoreDifficulty.HARD);
    }

    @Nested
    @DisplayName("listChores")
    class ListChores {

        @Test
        @DisplayName("delegates the household filter to the store (single fetch query)")
        void delegatesFilterToStore() {
            when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID))
                    .thenReturn(List.of(withParticipants(CHORE_ID, HOUSEHOLD_ID, true)));

            List<ChoreResponse> result = service.listChores(HOUSEHOLD_ID);

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().id()).isEqualTo(CHORE_ID);
            verify(choreRepository).findAllWithParticipants(HOUSEHOLD_ID);
        }

        @Test
        @DisplayName("null householdId returns all chores")
        void nullHouseholdId_ReturnsAll() {
            when(choreRepository.findAllWithParticipants(null)).thenReturn(List.of(
                    withParticipants(UUID.randomUUID(), HOUSEHOLD_ID, true),
                    withParticipants(UUID.randomUUID(), UUID.randomUUID(), false)));

            assertThat(service.listChores(null)).hasSize(2);
        }

        @Test
        @DisplayName("needsAttention is true only for chores with an empty rotation group")
        void needsAttention_ReflectsParticipants() {
            UUID withGroup = UUID.randomUUID();
            UUID withoutGroup = UUID.randomUUID();
            when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                    withParticipants(withGroup, HOUSEHOLD_ID, true),
                    withParticipants(withoutGroup, HOUSEHOLD_ID, false)));

            List<ChoreResponse> result = service.listChores(HOUSEHOLD_ID);

            assertThat(result).filteredOn(r -> r.id().equals(withGroup))
                    .singleElement().extracting(ChoreResponse::needsAttention).isEqualTo(false);
            assertThat(result).filteredOn(r -> r.id().equals(withoutGroup))
                    .singleElement().extracting(ChoreResponse::needsAttention).isEqualTo(true);
        }

        @Test
        @DisplayName("returns responsible, participant count, membership and pending state from batch reads")
        void returnsBoardState() {
            UUID other = UUID.randomUUID();
            when(currentUserProvider.getUserId()).thenReturn(USER_ID);
            when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                    new ChoreWithParticipants(chore(CHORE_ID, HOUSEHOLD_ID), List.of(
                            new ChoreParticipant(CHORE_ID, USER_ID, Instant.now(), false),
                            new ChoreParticipant(CHORE_ID, other, Instant.now(), false)))));
            when(rotationRepository.findAllByChoreIds(List.of(CHORE_ID))).thenReturn(List.of(
                    new RotationSchedule(CHORE_ID, List.of(USER_ID, other), 0, 4, Instant.now(), 1L)));
            when(scheduledSwapRepository.findByChoreIds(List.of(CHORE_ID))).thenReturn(List.of(
                    new ScheduledSwap(UUID.randomUUID(), CHORE_ID, USER_ID, other, 4, Instant.now()),
                    new ScheduledSwap(UUID.randomUUID(), CHORE_ID, other, USER_ID, 5, Instant.now())));
            when(completionRepository.findPendingByChoreIds(List.of(CHORE_ID))).thenReturn(List.of(
                    new ChoreCompletion(UUID.randomUUID(), CHORE_ID, other, Instant.now(),
                            ConfirmationStatus.PENDING, null, null, 4, 0L, null)));
            when(userClient.displayNamesOf(Set.of(other))).thenReturn(Map.of(other, "Богдан"));

            ChoreResponse result = service.listChores(HOUSEHOLD_ID).getFirst();

            assertThat(result.currentResponsible()).isEqualTo(new UserSummary(other, "Богдан"));
            assertThat(result.participantCount()).isEqualTo(2);
            assertThat(result.joined()).isTrue();
            assertThat(result.hasPendingCompletion()).isTrue();
            assertThat(result.needsAttention()).isFalse();
        }

        @Test
        @DisplayName("ignores pending completions of earlier cycles")
        void ignoresPendingOfEarlierCycle() {
            when(choreRepository.findAllWithParticipants(HOUSEHOLD_ID)).thenReturn(List.of(
                    withParticipants(CHORE_ID, HOUSEHOLD_ID, true)));
            when(rotationRepository.findAllByChoreIds(List.of(CHORE_ID))).thenReturn(List.of(
                    new RotationSchedule(CHORE_ID, List.of(USER_ID), 0, 3, Instant.now(), 1L)));
            when(completionRepository.findPendingByChoreIds(List.of(CHORE_ID))).thenReturn(List.of(
                    new ChoreCompletion(UUID.randomUUID(), CHORE_ID, USER_ID, Instant.now(),
                            ConfirmationStatus.PENDING, null, null, 2, 0L, null)));

            ChoreResponse result = service.listChores(HOUSEHOLD_ID).getFirst();

            assertThat(result.hasPendingCompletion()).isFalse();
            assertThat(result.currentResponsible().id()).isEqualTo(USER_ID);
            assertThat(result.joined()).isFalse();
        }
    }

    @Nested
    @DisplayName("getChore")
    class GetChore {

        @Test
        @DisplayName("returns response when chore exists")
        void returnsChore_WhenExists() {
            when(choreRepository.findByIdWithParticipants(CHORE_ID))
                    .thenReturn(Optional.of(withParticipants(CHORE_ID, HOUSEHOLD_ID, false)));

            ChoreResponse result = service.getChore(HOUSEHOLD_ID, CHORE_ID);

            assertThat(result.id()).isEqualTo(CHORE_ID);
            assertThat(result.needsAttention()).isTrue();
        }

        @Test
        @DisplayName("throws ResourceNotFoundException when not found")
        void throwsNotFound_WhenAbsent() {
            when(choreRepository.findByIdWithParticipants(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getChore(HOUSEHOLD_ID, CHORE_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");
        }
    }

    @Nested
    @DisplayName("updateChore")
    class UpdateChore {

        @Test
        @DisplayName("replaces editable fields, keeps id, household and createdAt")
        void replacesEditableFields() {
            when(currentUserProvider.getUserId()).thenReturn(USER_ID);
            Chore existing = chore(CHORE_ID, HOUSEHOLD_ID);
            when(choreRepository.findByIdWithParticipants(CHORE_ID))
                    .thenReturn(Optional.of(new ChoreWithParticipants(existing, List.of(participant()))));
            when(choreRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            ChoreResponse result = service.updateChore(HOUSEHOLD_ID, CHORE_ID, "Vacuum", "Living room", 14, false, ChoreDifficulty.MEDIUM);

            ArgumentCaptor<Chore> captor = ArgumentCaptor.forClass(Chore.class);
            verify(choreRepository).save(captor.capture());
            Chore saved = captor.getValue();
            assertThat(saved.id()).isEqualTo(CHORE_ID);
            assertThat(saved.householdId()).isEqualTo(HOUSEHOLD_ID);
            assertThat(saved.createdAt()).isEqualTo(existing.createdAt());
            assertThat(saved.name()).isEqualTo("Vacuum");
            assertThat(saved.description()).isEqualTo("Living room");
            assertThat(saved.recurrenceDays()).isEqualTo(14);
            assertThat(saved.requiresConfirmation()).isFalse();

            assertThat(result.needsAttention()).isFalse();
        }

        @Test
        @DisplayName("throws ResourceNotFoundException and saves nothing when chore is absent")
        void throwsNotFound_WhenAbsent() {
            when(choreRepository.findByIdWithParticipants(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateChore(HOUSEHOLD_ID, CHORE_ID, "Vacuum", null, 7, false, ChoreDifficulty.MEDIUM))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");

            verify(choreRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("deleteChore")
    class DeleteChore {

        @Test
        @DisplayName("deletes an existing chore")
        void deletesExisting() {
            when(currentUserProvider.getUserId()).thenReturn(USER_ID);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(CHORE_ID, HOUSEHOLD_ID)));

            service.deleteChore(HOUSEHOLD_ID, CHORE_ID);

            verify(choreRepository).deleteById(CHORE_ID);
        }

        @Test
        @DisplayName("throws ResourceNotFoundException and deletes nothing when chore is absent")
        void throwsNotFound_WhenAbsent() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteChore(HOUSEHOLD_ID, CHORE_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");

            verify(choreRepository, never()).deleteById(any());
        }
    }

    private Chore chore(UUID id, UUID householdId) {
        return new Chore(id, householdId, "Dishes", "Wash dishes", 3, true, ChoreDifficulty.MEDIUM, Instant.now());
    }

    private ChoreParticipant participant() {
        return new ChoreParticipant(CHORE_ID, USER_ID, Instant.now(), false);
    }

    private ChoreWithParticipants withParticipants(UUID choreId, UUID householdId, boolean hasParticipants) {
        List<ChoreParticipant> participants = hasParticipants
                ? List.of(new ChoreParticipant(choreId, USER_ID, Instant.now(), false))
                : List.of();
        return new ChoreWithParticipants(chore(choreId, householdId), participants);
    }
}