package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.CompletionRejectedEvent;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.exception.CompletionAlreadyExistsForCycleException;
import genius.project.orchestrate.chore.exception.CompletionDeletionForbiddenException;
import genius.project.orchestrate.chore.exception.CompletionNotDeletableException;
import genius.project.orchestrate.chore.exception.ConfirmerLacksPermissionException;
import genius.project.orchestrate.chore.exception.NoActiveAssignmentException;
import genius.project.orchestrate.chore.exception.NotCurrentResponsibleException;
import genius.project.orchestrate.chore.exception.SelfConfirmationNotAllowedException;
import genius.project.orchestrate.chore.exception.ConfirmerNotHouseholdMemberException;
import genius.project.orchestrate.chore.exception.InvalidConfirmationStatusException;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreCompletion;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Реалізація позначення виконання обов'язку та рішень щодо підтвердження.
 * <p>Кожна зміна виконується в одній транзакції: позначення створює запис виконання і, за потреби,
 * просуває ротацію; рішення змінює статус і просуває ротацію лише після підтвердження. Конфлікт
 * версій (одночасна зміна того самого запису) відкочує весь виклик, тому ротація не просувається
 * двічі.
 */
@Service
class ChoreCompletionServiceImpl implements ChoreCompletionService {

    private static final String COMPLETION = "completion";

    private static final Logger log = LoggerFactory.getLogger(ChoreCompletionServiceImpl.class);

    private final ChoreRepository ChoreRepository;
    private final ChoreCompletionRepository completionStore;
    private final RotationService rotationService;
    private final HouseholdClient householdClient;
    private final Clock clock;
    private final CurrentUserProvider currentUserProvider;
    private final UserClient userClient;
    private final ApplicationEventPublisher eventPublisher;

    ChoreCompletionServiceImpl(ChoreRepository ChoreRepository,
                               ChoreCompletionRepository completionStore,
                               RotationService rotationService,
                               HouseholdClient householdClient,
                               Clock clock,
                               CurrentUserProvider currentUserProvider,
                               UserClient userClient,
                               ApplicationEventPublisher eventPublisher) {
        this.ChoreRepository = ChoreRepository;
        this.completionStore = completionStore;
        this.rotationService = rotationService;
        this.householdClient = householdClient;
        this.clock = clock;
        this.currentUserProvider = currentUserProvider;
        this.userClient = userClient;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Відмічає виконання поточним відповідальним у поточному циклі ротації.
     * <p>Відповідальний і номер циклу беруться з одного читання розкладу. Для одного циклу
     * дозволено лише одне виконання, яке не відхилено: повторна спроба дає
     * {@code COMPLETION_ALREADY_EXISTS_FOR_CYCLE}. Від одночасних повторів додатково захищає
     * частковий унікальний індекс {@code uq_chore_completions_chore_cycle}.
     */
    @Override @AuditAction(action = "MARK_CHORE_COMPLETED")
    @RequireMember
    @Transactional
    public CompletionResponse markCompleted(UUID householdId, UUID choreId) {
        UUID userId = currentUserProvider.getUserId();
        Chore chore = getChoreOrThrow(householdId, choreId);

        RotationScheduleResponse schedule = rotationService.getSchedule(choreId)
                .filter(s -> s.currentResponsibleId() != null)
                .orElseThrow(() -> new NoActiveAssignmentException(choreId));

        if (!schedule.currentResponsibleId().equals(userId)) {
            throw new NotCurrentResponsibleException(userId);
        }

        int cycleNumber = schedule.cycleNumber();
        if (completionStore.existsActiveForCycle(choreId, cycleNumber)) {
            throw new CompletionAlreadyExistsForCycleException(choreId, cycleNumber);
        }

        ConfirmationStatus status = chore.requiresConfirmation()
                ? ConfirmationStatus.PENDING
                : ConfirmationStatus.NOT_REQUIRED;

        ChoreCompletion completion = completionStore.save(new ChoreCompletion(
                UUID.randomUUID(), choreId, userId, clock.instant(), status, null, null, cycleNumber, null, null));

        if (status == ConfirmationStatus.NOT_REQUIRED) {
            rotationService.advance(choreId);
        }

        log.info("Completion marked: completionId={}, choreId={}, userId={}, status={}, cycleNumber={}",
                completion.id(), choreId, userId, status, cycleNumber);
        return toResponse(completion);
    }

    @Override
    @RequireMember
    public List<CompletionResponse> listCompletions(UUID householdId, UUID choreId) {
        getChoreOrThrow(householdId, choreId);
        List<ChoreCompletion> completions = completionStore.findByChoreId(choreId).stream()
                .sorted(Comparator.comparing(ChoreCompletion::completedAt))
                .toList();
        Map<UUID, String> displayNames = userClient.displayNamesOf(completions.stream()
                .flatMap(completion -> Stream.of(completion.completedByUserId(), completion.confirmedByUserId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return completions.stream()
                .map(completion -> CompletionResponse.from(completion, displayNames))
                .toList();
    }

    @Override
    @RequireMember
    public CompletionResponse getCompletion(UUID householdId, UUID choreId, UUID completionId) {
        getChoreOrThrow(householdId, choreId);
        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of(COMPLETION, completionId));
        return toResponse(completion);
    }

    /**
     * Фіксує рішення щодо підтвердження виконання.
     * <p>Номер циклу виконання не змінюється. Ротація просувається лише підтвердженням виконання
     * поточного циклу: якщо виконання належить старішому циклу, статус змінюється, але
     * {@code advance} не викликається — інакше ротація просунулась би через застарілий запис.
     * Виконання без номера циклу (створені до міграції {@code V8}) поводяться як раніше.
     */
    @Override @AuditAction(action = "DECIDE_CONFIRMATION")
    @RequireMember
    @Transactional
    public CompletionResponse decideConfirmation(UUID householdId, UUID choreId, UUID completionId,
                                                 boolean approved, String comment) {
        UUID confirmedByUserId = currentUserProvider.getUserId();
        Chore chore = getChoreOrThrow(householdId, choreId);

        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of(COMPLETION, completionId));

        ConfirmationStatus targetStatus = approved ? ConfirmationStatus.CONFIRMED : ConfirmationStatus.REJECTED;

        if (!completion.status().canTransitionTo(targetStatus)) {
            throw new InvalidConfirmationStatusException(completionId, completion.status(), targetStatus);
        }

        if (completion.completedByUserId().equals(confirmedByUserId)) {
            throw new SelfConfirmationNotAllowedException();
        }

        requireConfirmationRight(chore.householdId(), confirmedByUserId);
        String rejectionComment = approved ? null : normalizeComment(comment);

        ChoreCompletion resolved = completionStore.save(new ChoreCompletion(
                completion.id(),
                completion.choreId(),
                completion.completedByUserId(),
                completion.completedAt(),
                targetStatus,
                confirmedByUserId,
                clock.instant(),
                completion.cycleNumber(),
                completion.version(),
                rejectionComment));

        if (approved && shouldAdvance(choreId, completion)) {
            rotationService.advance(choreId);
        }
        if (!approved) {
            eventPublisher.publishEvent(new CompletionRejectedEvent(
                    householdId, choreId, chore.name(), completionId, completion.completedByUserId(),
                    confirmedByUserId,
                    userClient.displayNamesOf(Set.of(confirmedByUserId)).get(confirmedByUserId),
                    rejectionComment));
        }

        log.info("Completion {}: completionId={}, choreId={}, by={}, cycleNumber={}",
                targetStatus, completionId, choreId, confirmedByUserId, completion.cycleNumber());
        return toResponse(resolved);
    }

    @Override @AuditAction(action = "DELETE_COMPLETION")
    @RequireMember
    @Transactional
    public void deleteCompletion(UUID householdId, UUID choreId, UUID completionId) {
        UUID actorId = currentUserProvider.getUserId();
        getChoreOrThrow(householdId, choreId);

        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of(COMPLETION, completionId));

        if (!completion.completedByUserId().equals(actorId)
                && !householdClient.hasPermission(householdId, actorId, MembershipPermission.MANAGE_CHORES)) {
            throw new CompletionDeletionForbiddenException(completionId, actorId);
        }

        if (completion.status() != ConfirmationStatus.PENDING
                && completion.status() != ConfirmationStatus.REJECTED) {
            throw new CompletionNotDeletableException(completionId, completion.status());
        }

        completionStore.deleteById(completionId);
        log.info("Completion deleted: completionId={}, choreId={}", completionId, choreId);
    }

    /**
     * Чи має підтвердження просунути ротацію.
     * <p>Ротація рухається лише тоді, коли виконання належить поточному циклу <b>і</b> його виконавець
     * досі є поточним відповідальним: застаріле або вже неактуальне виконання не має просувати чергу.
     * Обидва значення беруться з одного читання розкладу. Виконання без номера циклу поводяться як
     * раніше — ротація просувається.
     */
    private boolean shouldAdvance(UUID choreId, ChoreCompletion completion) {
        if (completion.cycleNumber() == null) {
            return true;
        }
        return rotationService.getSchedule(choreId)
                .map(schedule -> schedule.cycleNumber() == completion.cycleNumber()
                        && completion.completedByUserId().equals(schedule.currentResponsibleId()))
                .orElse(true);
    }

    /**
     * Перевіряє право підтверджувати: користувач має бути учасником дому обов'язку з правом
     * {@code CONFIRM_COMPLETIONS}. Власник дому має всі права, тому проходить обидві перевірки.
     * Учасником групи виконання цього обов'язку бути не обов'язково.
     */
    private void requireConfirmationRight(UUID householdId, UUID userId) {
        if (!householdClient.isMember(householdId, userId)) {
            throw new ConfirmerNotHouseholdMemberException(userId, householdId);
        }
        if (!householdClient.hasPermission(householdId, userId, MembershipPermission.CONFIRM_COMPLETIONS)) {
            throw new ConfirmerLacksPermissionException(userId, householdId);
        }
    }

    private static String normalizeComment(String comment) {
        if (comment == null || comment.isBlank()) {
            return null;
        }
        String trimmed = comment.strip();
        if (trimmed.length() > MAX_REJECTION_COMMENT_LENGTH) {
            throw new ValidationException("REJECTION_COMMENT_TOO_LONG",
                    "Rejection comment must be at most " + MAX_REJECTION_COMMENT_LENGTH + " characters.");
        }
        return trimmed;
    }

    private Chore getChoreOrThrow(UUID householdId, UUID choreId) {
        return ChoreRepository.findById(choreId)
                .filter(chore -> chore.householdId().equals(householdId))
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }

    private CompletionResponse toResponse(ChoreCompletion completion) {
        Set<UUID> userIds = Stream.of(completion.completedByUserId(), completion.confirmedByUserId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return CompletionResponse.from(completion, userClient.displayNamesOf(userIds));
    }
}
