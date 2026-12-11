package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreParticipant;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChoreParticipantServiceImplTest {

    @Mock private ChoreRepository choreRepository;
    @Mock private ChoreParticipantRepository participantStore;
    @Mock private RotationService rotationService;
    @Mock private CurrentUserProvider currentUserProvider;
    @Mock private HouseholdClient householdClient;
    @Mock private ChoreCompletionRepository completionRepository;
    @Mock private ScheduledSwapRepository scheduledSwapRepository;
    @Mock private UserClient userClient;
    @Mock private ChoreHouseholdIndex householdIndex;

    @org.mockito.Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private ChoreParticipantServiceImpl service;

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();

    @Nested
    @DisplayName("joinChore")
    class Join {

        @Test
        @DisplayName("saves and delegates to rotation")
        void savesAndDelegates() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_A)).thenReturn(true);
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(false);
            when(participantStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            ParticipantResponse result = service.joinChore(HOUSEHOLD_ID, CHORE_ID);

            verify(rotationService).addParticipant(CHORE_ID, USER_A);
            assertThat(result.user().id()).isEqualTo(USER_A);
            assertThat(result.addedByAdmin()).isFalse();
        }

        @Test
        @DisplayName("не-член дому не може приєднатися: NOT_HOUSEHOLD_MEMBER")
        void nonMember_Throws() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_A)).thenReturn(false);

            assertThatThrownBy(() -> service.joinChore(HOUSEHOLD_ID, CHORE_ID))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("NOT_HOUSEHOLD_MEMBER");

            verify(participantStore, never()).save(any());
            verify(rotationService, never()).addParticipant(any(), any());
        }

        @Test
        @DisplayName("duplicate: throws")
        void duplicate() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_A)).thenReturn(true);
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(true);

            assertThatThrownBy(() -> service.joinChore(HOUSEHOLD_ID, CHORE_ID))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("ALREADY_PARTICIPANT");

            verify(rotationService, never()).addParticipant(any(), any());
        }
    }

    @Nested
    @DisplayName("addParticipant")
    class AddParticipant {

        @Test
        @DisplayName("admin adds another user; actor resolved from provider")
        void adminAdds() {
            when(currentUserProvider.getUserId()).thenReturn(ADMIN);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_A)).thenReturn(true);
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(false);
            when(participantStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            ParticipantResponse result = service.addParticipant(HOUSEHOLD_ID, CHORE_ID, USER_A);

            verify(rotationService).addParticipant(CHORE_ID, USER_A);
            assertThat(result.user().id()).isEqualTo(USER_A);
            assertThat(result.addedByAdmin()).isTrue();
        }
    }

    @Nested
    @DisplayName("removeMember")
    class RemoveMember {

        @Test
        @DisplayName("self-leave: actor removes themselves")
        void selfLeave() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(true);

            service.removeMember(HOUSEHOLD_ID, CHORE_ID, USER_A);

            verify(participantStore).deleteByChoreIdAndUserId(CHORE_ID, USER_A);
            verify(rotationService).removeParticipant(CHORE_ID, USER_A);
        }

        @Test
        @DisplayName("admin removes another member")
        void adminRemoves() {
            when(currentUserProvider.getUserId()).thenReturn(ADMIN);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(true);

            service.removeMember(HOUSEHOLD_ID, CHORE_ID, USER_A);

            verify(participantStore).deleteByChoreIdAndUserId(CHORE_ID, USER_A);
            verify(rotationService).removeParticipant(CHORE_ID, USER_A);
        }

        @Test
        @DisplayName("unknown participant: throws")
        void unknown() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(false);

            assertThatThrownBy(() -> service.removeMember(HOUSEHOLD_ID, CHORE_ID, USER_A))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("isParticipant")
    class IsParticipant {

        @Test
        @DisplayName("true when exists")
        void exists() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(true);

            assertThat(service.isParticipant(CHORE_ID, USER_A)).isTrue();
        }

        @Test
        @DisplayName("false when absent")
        void absent() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.existsByChoreIdAndUserId(CHORE_ID, USER_A)).thenReturn(false);

            assertThat(service.isParticipant(CHORE_ID, USER_A)).isFalse();
        }
    }

    @Nested
    @DisplayName("currentCycleNumber")
    class CurrentCycleNumber {

        @Test
        @DisplayName("returns cycle from rotation schedule")
        void returnsCycle() {
            RotationScheduleResponse response = new RotationScheduleResponse(
                    CHORE_ID, List.of(new UserSummary(USER_A, null), new UserSummary(USER_B, null)),
                    new UserSummary(USER_A, null), 7, Instant.now());
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(response));

            assertThat(service.currentCycleNumber(CHORE_ID)).isEqualTo(7);
        }

        @Test
        @DisplayName("no schedule: throws")
        void noSchedule() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.currentCycleNumber(CHORE_ID))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("getCurrentAssignment")
    class GetCurrentAssignment {

        @Test
        @DisplayName("returns assignment when non-empty")
        void returnsAssignment() {
            AssignmentResponse assignment = new AssignmentResponse(CHORE_ID, new UserSummary(USER_A, null), 3, Instant.now(), null, false);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(rotationService.getCurrentAssignment(CHORE_ID))
                    .thenReturn(Optional.of(assignment));

            Optional<AssignmentResponse> result = service.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID);

            assertThat(result).isPresent();
            assertThat(result.get().currentResponsible().id()).isEqualTo(USER_A);
        }

        @Test
        @DisplayName("returns empty when schedule empty")
        void empty() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(rotationService.getCurrentAssignment(CHORE_ID)).thenReturn(Optional.empty());

            assertThat(service.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID)).isEmpty();
        }
    }

    @Nested
    @DisplayName("ChoreClient: назва й учасники")
    class ClientQueries {

        @Test
        @DisplayName("nameOf повертає назву обов'язку")
        void nameOf() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));

            assertThat(service.nameOf(CHORE_ID)).isEqualTo("Dishes");
        }

        @Test
        @DisplayName("participantIdsOf повертає ідентифікатори учасників групи")
        void participantIdsOf() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.findByChoreId(CHORE_ID)).thenReturn(List.of(
                    new ChoreParticipant(CHORE_ID, USER_A, Instant.now(), false),
                    new ChoreParticipant(CHORE_ID, USER_B, Instant.now(), true)));

            assertThat(service.participantIdsOf(CHORE_ID)).containsExactly(USER_A, USER_B);
        }

        @Test
        @DisplayName("невідомий обов'язок: ResourceNotFoundException")
        void unknownChore() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.participantIdsOf(CHORE_ID))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("listParticipants")
    class ListParticipants {

        @Test
        @DisplayName("повертає учасників із показаними іменами")
        void returnsParticipantsWithDisplayNames() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));
            when(participantStore.findByChoreId(CHORE_ID)).thenReturn(List.of(
                    new ChoreParticipant(CHORE_ID, USER_A, NOW, false),
                    new ChoreParticipant(CHORE_ID, USER_B, NOW, true)));
            when(userClient.displayNamesOf(any())).thenReturn(
                    java.util.Map.of(USER_A, "Анна", USER_B, "Богдан"));

            List<ParticipantResponse> participants = service.listParticipants(HOUSEHOLD_ID, CHORE_ID);

            assertThat(participants).hasSize(2);
            assertThat(participants.get(0).user().id()).isEqualTo(USER_A);
            assertThat(participants.get(0).user().displayName()).isEqualTo("Анна");
            assertThat(participants.get(1).user().id()).isEqualTo(USER_B);
            assertThat(participants.get(1).addedByAdmin()).isTrue();
        }

        @Test
        @DisplayName("обов'язок іншого дому: RESOURCE_NOT_FOUND")
        void otherHouseholdChore_NotFound() {
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore()));

            assertThatThrownBy(() -> service.listParticipants(UUID.randomUUID(), CHORE_ID))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");
        }
    }
    private Chore chore() {
        return new Chore(CHORE_ID, HOUSEHOLD_ID, "Dishes", null, 7, false, ChoreDifficulty.MEDIUM, Instant.now());
    }
}