package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.exception.CompletionDeletionForbiddenException;
import genius.project.orchestrate.chore.exception.InvalidConfirmationStatusException;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import genius.project.orchestrate.chore.CompletionRejectedEvent;
import genius.project.orchestrate.common.exception.ValidationException;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChoreCompletionServiceImplTest {

    @Mock
    private ChoreRepository choreRepository;

    @Mock
    private ChoreCompletionRepository completionStore;

    @Mock
    private RotationService rotationService;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private HouseholdClient householdClient;

    @Mock
    private UserClient userClient;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @org.mockito.Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private ChoreCompletionServiceImpl service;

    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final UUID USER_C = UUID.randomUUID();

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
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.markCompleted(HOUSEHOLD_ID, CHORE_ID);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.NOT_REQUIRED);
            verify(rotationService).advance(CHORE_ID);
        }

        @Test
        @DisplayName("chore with confirmation: status PENDING, rotation does not advance")
        void withConfirmation_StatusPending_NoRotation() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));

            CompletionResponse result = service.markCompleted(HOUSEHOLD_ID, CHORE_ID);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.PENDING);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("non-responsible user throws BusinessRuleViolationException")
        void nonResponsible_Throws() {
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A)));

            assertThatThrownBy(() -> service.markCompleted(HOUSEHOLD_ID, CHORE_ID))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("NOT_CURRENT_RESPONSIBLE");

            verify(completionStore, never()).save(any());
        }

        @Test
        @DisplayName("no active responsible throws BusinessRuleViolationException")
        void noResponsible_Throws() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.markCompleted(HOUSEHOLD_ID, CHORE_ID))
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
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            CompletionResponse result = service.getCompletion(HOUSEHOLD_ID, CHORE_ID, c.id());

            assertThat(result.id()).isEqualTo(c.id());
        }

        @Test
        @DisplayName("throws when completion belongs to different chore")
        void throwsWhenDifferentChore() {
            ChoreCompletion other = new ChoreCompletion(
                    UUID.randomUUID(), UUID.randomUUID(), USER_A, Instant.now(),
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null, null);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findById(other.id())).thenReturn(Optional.of(other));

            assertThatThrownBy(() -> service.getCompletion(HOUSEHOLD_ID, CHORE_ID, other.id()))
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
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null, null);
            ChoreCompletion second = new ChoreCompletion(
                    UUID.randomUUID(), CHORE_ID, USER_A, t2,
                    ConfirmationStatus.NOT_REQUIRED, null, null, null, null, null);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(false)));
            when(completionStore.findByChoreId(CHORE_ID)).thenReturn(List.of(second, first));

            List<CompletionResponse> result = service.listCompletions(HOUSEHOLD_ID, CHORE_ID);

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
            ChoreCompletion pending = completionWithCycle(USER_A, ConfirmationStatus.PENDING, 5);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A, 5)));

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.CONFIRMED);
            assertThat(result.confirmedBy().id()).isEqualTo(USER_B);
            assertThat(result.completedBy().id()).isEqualTo(USER_A);
            verify(rotationService).advance(CHORE_ID);
        }

        @Test
        @DisplayName("відхилення зберігає коментар і надсилає подію виконавцю")
        void rejected_WithComment_StoresCommentAndPublishesEvent() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(userClient.displayNamesOf(any())).thenReturn(Map.of(USER_B, "Богдан"));
            givenConfirmationRight(USER_B);

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), false,
                    "  Під раковиною лишився посуд  ");

            assertThat(result.rejectionComment()).isEqualTo("Під раковиною лишився посуд");
            ArgumentCaptor<CompletionRejectedEvent> captor = ArgumentCaptor.forClass(CompletionRejectedEvent.class);
            verify(eventPublisher).publishEvent(captor.capture());
            CompletionRejectedEvent event = captor.getValue();
            assertThat(event.executorId()).isEqualTo(USER_A);
            assertThat(event.rejectedById()).isEqualTo(USER_B);
            assertThat(event.rejectedByName()).isEqualTo("Богдан");
            assertThat(event.choreName()).isEqualTo("Dishes");
            assertThat(event.comment()).isEqualTo("Під раковиною лишився посуд");
            assertThat(event.householdId()).isEqualTo(HOUSEHOLD_ID);
        }

        @Test
        @DisplayName("підтвердження ігнорує коментар і не надсилає подію відхилення")
        void approved_IgnoresCommentAndPublishesNothing() {
            ChoreCompletion pending = completionWithCycle(USER_A, ConfirmationStatus.PENDING, 5);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A, 5)));

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, "Добре");

            assertThat(result.rejectionComment()).isNull();
            verifyNoInteractions(eventPublisher);
        }

        @Test
        @DisplayName("занадто довгий коментар відхиляється без збереження")
        void rejected_WithTooLongComment_Fails() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            givenConfirmationRight(USER_B);

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), false,
                    "x".repeat(501)))
                    .isInstanceOf(ValidationException.class);
            verify(completionStore, never()).save(any());
            verifyNoInteractions(eventPublisher);
        }

        @Test
        @DisplayName("approved=false: status REJECTED, rotation does not advance")
        void rejected_NoRotation() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), false, null);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.REJECTED);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("виконання зі старішого циклу: статус змінюється, ротація не рухається")
        void staleCycle_NoAdvance() {
            ChoreCompletion pending = completionWithCycle(USER_A, ConfirmationStatus.PENDING, 1);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A, 5)));

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.CONFIRMED);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("поточний цикл, але виконавець уже не відповідальний: ротація не рухається")
        void performerNoLongerResponsible_NoAdvance() {
            ChoreCompletion pending = completionWithCycle(USER_A, ConfirmationStatus.PENDING, 5);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_C, 5)));

            CompletionResponse result = service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null);

            assertThat(result.status()).isEqualTo(ConfirmationStatus.CONFIRMED);
            verify(rotationService, never()).advance(any());
        }

        @Test
        @DisplayName("поточний цикл і виконавець — поточний відповідальний: ротація рухається один раз")
        void currentCycleAndResponsible_AdvancesOnce() {
            ChoreCompletion pending = completionWithCycle(USER_A, ConfirmationStatus.PENDING, 5);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(completionStore.save(any())).thenAnswer(inv -> inv.getArgument(0));
            givenConfirmationRight(USER_B);
            when(rotationService.getSchedule(CHORE_ID)).thenReturn(Optional.of(schedule(USER_A, 5)));

            service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null);

            verify(rotationService).advance(CHORE_ID);
        }

        @Test
        @DisplayName("підтверджувач не є учасником дому: CONFIRMER_NOT_HOUSEHOLD_MEMBER")
        void confirmerNotMember_Throws() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_B)).thenReturn(false);

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("CONFIRMER_NOT_HOUSEHOLD_MEMBER");

            verify(completionStore, never()).save(any());
        }

        @Test
        @DisplayName("учасник дому без права CONFIRM_COMPLETIONS: CONFIRMER_LACKS_PERMISSION")
        void confirmerWithoutPermission_Throws() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));
            when(householdClient.isMember(HOUSEHOLD_ID, USER_B)).thenReturn(true);
            when(householdClient.hasPermission(HOUSEHOLD_ID, USER_B, MembershipPermission.CONFIRM_COMPLETIONS))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("CONFIRMER_LACKS_PERMISSION");

            verify(completionStore, never()).save(any());
        }

        @Test
        @DisplayName("self-confirmation throws BusinessRuleViolationException")
        void selfConfirmation_Throws() {
            ChoreCompletion pending = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(pending.id())).thenReturn(Optional.of(pending));

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, pending.id(), true, null))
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
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(resolved.id())).thenReturn(Optional.of(resolved));

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, resolved.id(), approved, null))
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
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(confirmed.id())).thenReturn(Optional.of(confirmed));

            assertThatThrownBy(() -> service.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, confirmed.id(), true, null))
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
            lenient().when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            service.deleteCompletion(HOUSEHOLD_ID, CHORE_ID, c.id());

            verify(completionStore).deleteById(c.id());
        }

        @ParameterizedTest
        @CsvSource({"CONFIRMED", "NOT_REQUIRED"})
        @DisplayName("CONFIRMED and NOT_REQUIRED completions cannot be deleted")
        void nonDeletableStatuses(ConfirmationStatus status) {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, status);
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));

            assertThatThrownBy(() -> service.deleteCompletion(HOUSEHOLD_ID, CHORE_ID, c.id()))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_NOT_DELETABLE");

            verify(completionStore, never()).deleteById(any());
        }

        @Test
        @DisplayName("completion of another chore is reported as not found")
        void completionOfOtherChore_NotFound() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            ChoreCompletion foreign = new ChoreCompletion(UUID.randomUUID(), UUID.randomUUID(), USER_A,
                    Instant.now(), ConfirmationStatus.PENDING, null, null, null, null, null);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(foreign.id())).thenReturn(Optional.of(foreign));

            assertThatThrownBy(() -> service.deleteCompletion(HOUSEHOLD_ID, CHORE_ID, foreign.id()))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_NOT_FOUND");

            verify(completionStore, never()).deleteById(any());
        }

        @Test
        @DisplayName("another resident without MANAGE_CHORES cannot delete: COMPLETION_DELETE_FORBIDDEN")
        void otherResidentWithoutManageChores_Forbidden() {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.PENDING);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));
            when(householdClient.hasPermission(HOUSEHOLD_ID, USER_B, MembershipPermission.MANAGE_CHORES))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.deleteCompletion(HOUSEHOLD_ID, CHORE_ID, c.id()))
                    .isInstanceOf(CompletionDeletionForbiddenException.class)
                    .extracting("errorCode").isEqualTo("COMPLETION_DELETE_FORBIDDEN");
            verify(completionStore, never()).deleteById(any());
        }

        @Test
        @DisplayName("a resident with MANAGE_CHORES deletes someone else's completion")
        void managerDeletesOthersCompletion() {
            ChoreCompletion c = completion(UUID.randomUUID(), USER_A, ConfirmationStatus.REJECTED);
            when(currentUserProvider.getUserId()).thenReturn(USER_B);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));
            when(completionStore.findById(c.id())).thenReturn(Optional.of(c));
            when(householdClient.hasPermission(HOUSEHOLD_ID, USER_B, MembershipPermission.MANAGE_CHORES))
                    .thenReturn(true);

            service.deleteCompletion(HOUSEHOLD_ID, CHORE_ID, c.id());

            verify(completionStore).deleteById(c.id());
        }

        @Test
        @DisplayName("a chore of another household is reported as not found")
        void choreOfOtherHousehold_NotFound() {
            when(currentUserProvider.getUserId()).thenReturn(USER_A);
            when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(chore(true)));

            assertThatThrownBy(() -> service.deleteCompletion(UUID.randomUUID(), CHORE_ID, UUID.randomUUID()))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .extracting("errorCode").isEqualTo("CHORE_NOT_FOUND");
        }
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private Chore chore(boolean requiresConfirmation) {
        return new Chore(CHORE_ID, HOUSEHOLD_ID, "Dishes", null, 7, requiresConfirmation, ChoreDifficulty.MEDIUM, Instant.now());
    }

    private ChoreCompletion completion(UUID id, UUID completedBy, ConfirmationStatus status) {
        return new ChoreCompletion(id, CHORE_ID, completedBy, Instant.now(), status, null, null, null, null, null);
    }

    /** Розклад із одним відповідальним і заданим номером циклу. */
    private RotationScheduleResponse schedule(UUID responsible) {
        return schedule(responsible, 1);
    }
    /** Розклад із одним відповідальним і вказаним номером циклу. */
    private RotationScheduleResponse schedule(UUID responsible, int cycleNumber) {
        return new RotationScheduleResponse(CHORE_ID, List.of(new UserSummary(responsible, null)),
                new UserSummary(responsible, null), cycleNumber, Instant.now());
    }

    /** Виконання з явним номером циклу. */
    private ChoreCompletion completionWithCycle(UUID completedBy, ConfirmationStatus status, int cycleNumber) {
        return new ChoreCompletion(UUID.randomUUID(), CHORE_ID, completedBy, Instant.now(), status,
                null, null, cycleNumber, null, null);
    }

    /** Підтверджувач є учасником дому з правом CONFIRM_COMPLETIONS. */
    private void givenConfirmationRight(UUID userId) {
        when(householdClient.isMember(HOUSEHOLD_ID, userId)).thenReturn(true);
        when(householdClient.hasPermission(HOUSEHOLD_ID, userId, MembershipPermission.CONFIRM_COMPLETIONS))
                .thenReturn(true);
    }

}