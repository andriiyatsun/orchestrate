package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreCompletionService;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Реалізація позначення виконання обов'язку та рішень щодо підтвердження.
 * <p>Кожна зміна виконується в одній транзакції: позначення створює запис виконання і, за потреби,
 * просуває ротацію; рішення змінює статус і просуває ротацію лише після підтвердження. Конфлікт
 * версій (одночасна зміна того самого запису) відкочує весь виклик, тому ротація не просувається
 * двічі.
 */
@Service
class ChoreCompletionServiceImpl implements ChoreCompletionService {

    private static final Logger log = LoggerFactory.getLogger(ChoreCompletionServiceImpl.class);

    private final ChoreRepository ChoreRepository;
    private final ChoreCompletionRepository completionStore;
    private final RotationService rotationService;
    private final CurrentUserProvider currentUserProvider;

    ChoreCompletionServiceImpl(ChoreRepository ChoreRepository,
                               ChoreCompletionRepository completionStore,
                               RotationService rotationService,
                               CurrentUserProvider currentUserProvider) {
        this.ChoreRepository = ChoreRepository;
        this.completionStore = completionStore;
        this.rotationService = rotationService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * Відмічає виконання поточним відповідальним у поточному циклі ротації.
     * <p>Відповідальний і номер циклу беруться з одного читання розкладу. Для одного циклу
     * дозволено лише одне виконання, яке не відхилено: повторна спроба дає
     * {@code COMPLETION_ALREADY_EXISTS_FOR_CYCLE}. Від одночасних повторів додатково захищає
     * частковий унікальний індекс {@code uq_chore_completions_chore_cycle}.
     */
    @Override @AuditAction(action = "MARK_CHORE_COMPLETED")
    @Transactional
    public CompletionResponse markCompleted(UUID choreId) {
        UUID userId = currentUserProvider.getUserId();
        Chore chore = getChoreOrThrow(choreId);

        RotationScheduleResponse schedule = rotationService.getSchedule(choreId)
                .filter(s -> s.currentResponsibleUserId() != null)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "NO_ACTIVE_ASSIGNMENT",
                        "This chore has no active participants; nobody can mark it as done yet."));

        if (!schedule.currentResponsibleUserId().equals(userId)) {
            throw new BusinessRuleViolationException(
                    "NOT_CURRENT_RESPONSIBLE",
                    "User '%s' is not the current responsible for this chore's cycle.".formatted(userId));
        }

        int cycleNumber = schedule.cycleNumber();
        if (completionStore.existsActiveForCycle(choreId, cycleNumber)) {
            throw new BusinessRuleViolationException(
                    "COMPLETION_ALREADY_EXISTS_FOR_CYCLE",
                    "Chore '%s' already has a completion for cycle %d; it must be confirmed, rejected or deleted first."
                            .formatted(choreId, cycleNumber));
        }

        ConfirmationStatus status = chore.requiresConfirmation()
                ? ConfirmationStatus.PENDING
                : ConfirmationStatus.NOT_REQUIRED;

        ChoreCompletion completion = completionStore.save(new ChoreCompletion(
                UUID.randomUUID(), choreId, userId, Instant.now(), status, null, null, cycleNumber, null));

        if (status == ConfirmationStatus.NOT_REQUIRED) {
            rotationService.advance(choreId);
        }

        log.info("Completion marked: completionId={}, choreId={}, userId={}, status={}, cycleNumber={}",
                completion.id(), choreId, userId, status, cycleNumber);
        return CompletionResponse.from(completion);
    }

    @Override
    public List<CompletionResponse> listCompletions(UUID choreId) {
        getChoreOrThrow(choreId);
        return completionStore.findByChoreId(choreId).stream()
                .sorted(Comparator.comparing(ChoreCompletion::completedAt))
                .map(CompletionResponse::from)
                .toList();
    }

    @Override
    public CompletionResponse getCompletion(UUID choreId, UUID completionId) {
        getChoreOrThrow(choreId);
        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of("completion", completionId));
        return CompletionResponse.from(completion);
    }

    /**
     * Фіксує рішення щодо підтвердження виконання.
     * <p>Номер циклу виконання не змінюється. Ротація просувається лише підтвердженням виконання
     * поточного циклу: якщо виконання належить старішому циклу, статус змінюється, але
     * {@code advance} не викликається — інакше ротація просунулась би через застарілий запис.
     * Виконання без номера циклу (створені до міграції {@code V8}) поводяться як раніше.
     */
    @Override @AuditAction(action = "DECIDE_CONFIRMATION")
    @Transactional
    public CompletionResponse decideConfirmation(UUID choreId, UUID completionId, boolean approved) {
        UUID confirmedByUserId = currentUserProvider.getUserId();
        getChoreOrThrow(choreId);

        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of("completion", completionId));

        ConfirmationStatus targetStatus = approved ? ConfirmationStatus.CONFIRMED : ConfirmationStatus.REJECTED;

        if (!completion.status().canTransitionTo(targetStatus)) {
            throw new InvalidConfirmationStatusException(completionId, completion.status(), targetStatus);
        }

        if (completion.completedByUserId().equals(confirmedByUserId)) {
            throw new BusinessRuleViolationException(
                    "SELF_CONFIRMATION_NOT_ALLOWED",
                    "A member cannot confirm or reject their own completion.");
        }

        ChoreCompletion resolved = completionStore.save(new ChoreCompletion(
                completion.id(),
                completion.choreId(),
                completion.completedByUserId(),
                completion.completedAt(),
                targetStatus,
                confirmedByUserId,
                Instant.now(),
                completion.cycleNumber(),
                completion.version()));

        if (approved && isCurrentCycle(choreId, completion.cycleNumber())) {
            rotationService.advance(choreId);
        }

        log.info("Completion {}: completionId={}, choreId={}, by={}, cycleNumber={}",
                targetStatus, completionId, choreId, confirmedByUserId, completion.cycleNumber());
        return CompletionResponse.from(resolved);
    }

    @Override @AuditAction(action = "DELETE_COMPLETION")
    @Transactional
    public void deleteCompletion(UUID choreId, UUID completionId) {
        getChoreOrThrow(choreId);

        ChoreCompletion completion = completionStore.findById(completionId)
                .filter(c -> c.choreId().equals(choreId))
                .orElseThrow(() -> ResourceNotFoundException.of("completion", completionId));

        if (completion.status() != ConfirmationStatus.PENDING
                && completion.status() != ConfirmationStatus.REJECTED) {
            throw new BusinessRuleViolationException(
                    "COMPLETION_NOT_DELETABLE",
                    "Completion '%s' has status %s and can no longer be deleted."
                            .formatted(completionId, completion.status()));
        }

        completionStore.deleteById(completionId);
        log.info("Completion deleted: completionId={}, choreId={}", completionId, choreId);
    }

    /**
     * Чи належить виконання поточному циклу ротації. Виконання без номера циклу вважається
     * поточним — для них збережено попередню поведінку.
     */
    private boolean isCurrentCycle(UUID choreId, Integer cycleNumber) {
        if (cycleNumber == null) {
            return true;
        }
        return rotationService.getSchedule(choreId)
                .map(schedule -> schedule.cycleNumber() == cycleNumber)
                .orElse(true);
    }

    private Chore getChoreOrThrow(UUID choreId) {
        return ChoreRepository.findById(choreId)
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
    }
}