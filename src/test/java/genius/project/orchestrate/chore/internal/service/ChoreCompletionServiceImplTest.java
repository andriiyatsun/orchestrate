package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.exception.InvalidConfirmationStatusException;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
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
class ChoreCompletionServiceImplTest {

    @Mock
    private ChoreRepository ChoreRepository;

    @Mock
    private ChoreCompletionRepository completionStore;

    @Mock
    private RotationService rotationService;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @InjectMocks
    private ChoreCompletionServiceImpl service;

    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();

    // -------------------------------------------------------------------------
    // markCompleted
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("markCompleted")
    class MarkCompleted {

        @Test
        @DisplayName("chore without confirmation: status NOT_REQUIRED, rotation advances")
        void withoutConfirmation_AdvancesRotation() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.markCompleted(CHORE_ID);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.NOT_REQUIRED);
            verify(rotationService).advance(CHORE_ID);
        }

        @Test
        @DisplayName("chore with confirmation: status PENDING, rotation does not advance")
        void withConfirmation_StatusPending_NoRotation() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.markCompleted(CHORE_ID);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.PENDING);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("non-responsible user throws BusinessRuleViolationException")
        void nonResponsible_Throws() {
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));

            assertThatThrownBy(() -> service.markCompleted(CHORE_ID))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("NOT_CURRENT_RESPONSIBLE");

            verify(completionStore, never()).save(any());
        }

        @Test
        @DisplayName("no active responsible throws BusinessRuleViolationException")
        void noResponsible_Throws() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.markCompleted(CHORE_ID))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("NO_ACTIVE_ASSIGNMENT");

            verify(completionStore, never()).save(any());
        }
    }

    // -------------------------------------------------------------------------
    // getCompletion / listCompletions
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("getCompletion")
    class GetCompletion {

        @Test
        @DisplayName("returns completion when choreId matches")
        void returnsCompletion_WhenMatches() {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.NOT_REQUIRED);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            CompletionResponse result = service.getCompletion(CHORE_ID, c.id());

            assertThat(result.id()).isEqualTo(c.id());
        }

        @Test
        @DisplayName("throws when completion belongs to different chore")
        void throwsWhenDifferentChore() {
            ChoreCompletion other = new ChoreCompletion(
                    UUID.randomUUID(), UUID.randomUUID(), USER_A, Instant.now(),
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findById(other.id())).thenReturn(Optional.of(other));

            assertThatThrownBy(() -> service.getCompletion(CHORE_ID, other.id()))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_NOT_FOUND");
        }

        @Test
        @DisplayName("listCompletions returns sorted list")
        void listCompletions_ReturnsSorted() {
            Instant t1 = Instant.now().minusSeconds(10);
            Instant t2 = Instant.now();
            ChoreCompletion first = new ChoreCompletion(
                    UUID.randomUUID(), CHORE_ID, USER_A, t1,
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null);
            ChoreCompletion second = new ChoreCompletion(
                    UUID.randomUUID(), CHORE_ID, USER_A, t2,
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findByChoreId(CHORE_ID)).thenReturn(List.of(second, first));

            List<CompletionResponse> result = service.listCompletions(CHORE_ID);

            assertThat(result.get(0).completedAt()).isEqualTo(t1);
            assertThat(result.get(1).completedAt()).isEqualTo(t2);
        }
    }

    // -------------------------------------------------------------------------
    // decideConfirmation
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("decideConfirmation")
    class DecideConfirmation {

        @Test
        @DisplayName("approved=true: status CONFIRMED, rotation advances")
        void approved_Confirmed_AdvancesRotation() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.decideConfirmation(CHORE_ID, pending.id(), true);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.CONFIRMED);
            assertThat(result.confirmedByUserId()).isEqualTo(USER_B);
            verify(rotationService).advance(CHORE_ID);
        }

        @Test
        @DisplayName("approved=false: status REJECTED, rotation does not advance")
        void rejected_NoRotation() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.decideConfirmation(CHORE_ID, pending.id(), false);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.REJECTED);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("self-confirmation throws BusinessRuleViolationException")
        void selfConfirmation_Throws() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));

            assertThatThrownBy(() -> service.decideConfirmation(CHORE_ID, pending.id(), true))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("SELF_CONFIRMATION_NOT_ALLOWED");

            verify(completionStore, never()).save(any());
        }

        @ParameterizedTest(name = "{0} + approved={1} -> InvalidConfirmationStatusException")
        @CsvSource({
                "NOT_REQUIRED, true",
                "NOT_REQUIRED, false",
                "CONFIRMED,    true",
                "CONFIRMED,    false",
                "REJECTED,     true",
                "REJECTED,     false"
        })
        @DisplayName("non-PENDING status throws InvalidConfirmationStatusException, nothing saved")
        void nonPending_Throws(ConfirmationStatus current, boolean approved) {
            ChoreCompletion resolved = completion(UUID.randomUUID(), USER_A, current);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(resolved.id())).thenReturn(Optional.of(resolved));

            assertThatThrownBy(() -> service.decideConfirmation(CHORE_ID, resolved.id(), approved))
                    .isInstanceOf(InvalidConfirmationStatusException.class)
                    .extracting("errorCode").isEqualTo("INVALID_CONFIRMATION_STATUS");

            verify(completionStore, never()).save(any());
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("transition guard runs before self-confirmation check")
        void guardRunsBeforeSelfConfirmationCheck() {
            ChoreCompletion confirmed = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.CONFIRMED);
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(confirmed.id())).thenReturn(Optional.of(confirmed));

            assertThatThrownBy(() -> service.decideConfirmation(CHORE_ID, confirmed.id(), true))
                    .isInstanceOf(InvalidConfirmationStatusException.class);

            verify(completionStore, never()).save(any());
        }
    }

    // -------------------------------------------------------------------------
    // deleteCompletion
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("deleteCompletion")
    class DeleteCompletion {

        @ParameterizedTest
        @CsvSource({"PENDING", "REJECTED"})
        @DisplayName("PENDING and REJECTED completions are deleted")
        void deletableStatuses(ConfirmationStatus status) {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, status);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            service.deleteCompletion(CHORE_ID, c.id());

            verify(completionStore).deleteById(c.id());
        }

        @ParameterizedTest
        @CsvSource({"CONFIRMED", "NOT_REQUIRED"})
        @DisplayName("CONFIRMED and NOT_REQUIRED completions cannot be deleted")
        void nonDeletableStatuses(ConfirmationStatus status) {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, status);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            assertThatThrownBy(() -> service.deleteCompletion(CHORE_ID, c.id()))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_NOT_DELETABLE");

            verify(completionStore, never()).deleteById(any());
        }

        @Test
        @DisplayName("completion of another chore is reported as not found")
        void completionOfOtherChore_NotFound() {
            ChoreCompletion foreign = new ChoreCompletion(UUID.randomUUID(), UUID.randomUUID(), USER_A,
                    Instant.now(), ConfirmationStatus.PENDING, null, null, null, null);
            when(ChoreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(foreign.id())).thenReturn(Optional.of(foreign));

            assertThatThrownBy(() -> service.deleteCompletion(CHORE_ID, foreign.id()))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_NOT_FOUND");

            verify(completionStore, never()).deleteById(any());
        }
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private Chore chore(boolean requiresConfirmation) {
        return new Chore(CHORE_ID, HOUSEHOLD_ID, "Dishes", null, 7, requiresConfirmation, Instant.now());
    }

    private ChoreCompletion completion(UUID id, UUID completedBy, ConfirmationStatus status) {
        return new ChoreCompletion(id, CHORE_ID, completedBy, Instant.now(), status, null, null, null, null);
    }

    /** Розклад із одним відповідальним і заданим номером циклу. */
    private RotationScheduleResponse schedule(UUID responsible) {
        return new RotationScheduleResponse(CHORE_ID, List.of(responsible), responsible, 1, Instant.now());
    }
}