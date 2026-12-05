package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.TurnSwapRequestedEvent;
import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.common.exception.InvalidCycleNumberException;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.swap.SwapRequestService;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.dto.SwapRequestRequest;
import genius.project.orchestrate.swap.dto.SwapRequestResponse;
import genius.project.orchestrate.swap.dto.SwapRequestStatusRequest;
import genius.project.orchestrate.swap.dto.SwapRequestSummaryResponse;
import genius.project.orchestrate.swap.dto.SwapRequestUpdateRequest;
import genius.project.orchestrate.swap.exception.DuplicateSwapRequestException;
import genius.project.orchestrate.swap.exception.InvalidSwapRequestRecipientException;
import genius.project.orchestrate.swap.exception.InvalidSwapRequestStatusException;
import genius.project.orchestrate.swap.exception.NotChoreParticipantException;
import genius.project.orchestrate.swap.exception.NotInSameGroupException;
import genius.project.orchestrate.swap.exception.NotSwapRequestInitiatorException;
import genius.project.orchestrate.swap.exception.NotSwapRequestReceiverException;
import genius.project.orchestrate.swap.exception.SwapBlockedByPendingCompletionException;
import genius.project.orchestrate.swap.exception.SwapConflictsWithScheduledSwapException;
import genius.project.orchestrate.swap.exception.SwapHasNoEffectInCycleException;
import genius.project.orchestrate.swap.exception.SwapRequestNotEditableException;
import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Реалізація життєвого циклу запиту на обмін чергою: створення, зміна умов, відповідь отримувача
 * та видалення.
 * <p>Зміни статусу виконуються в транзакції. Прийняття публікує {@link TurnSwapRequestedEvent},
 * який слухач модуля {@code chore} обробляє синхронно в цій самій транзакції, тому збій зміни
 * порядку ротації відкочує й статус запиту.
 */
@Service
class SwapRequestServiceImpl implements SwapRequestService {

    private static final Logger log = LoggerFactory.getLogger(SwapRequestServiceImpl.class);

    private static final int MAX_CYCLE_LOOKAHEAD = 10;

    private final SwapRequestRepository repository;
    private final CurrentUserProvider currentUserProvider;
    private final ChoreClient choreClient;
    private final ApplicationEventPublisher eventPublisher;
    private final SwapRequestResponseMapper responseMapper;
    private final Clock clock;

    SwapRequestServiceImpl(SwapRequestRepository repository,
                                  CurrentUserProvider currentUserProvider,
                                  ChoreClient choreClient,
                                  ApplicationEventPublisher eventPublisher,
                                  SwapRequestResponseMapper responseMapper,
                                  Clock clock) {
        this.repository = repository;
        this.currentUserProvider = currentUserProvider;
        this.choreClient = choreClient;
        this.eventPublisher = eventPublisher;
        this.responseMapper = responseMapper;
        this.clock = clock;
    }

    @Override
    @RequireMember
    @Transactional(readOnly = true)
    public List<SwapRequestResponse> getSwapRequests(UUID householdId, UUID choreId) {
        requireChoreInHousehold(householdId, choreId);
        return repository.findByChoreId(choreId).stream()
                .map(responseMapper::toResponse)
                .toList();
    }

    @Override
    @RequireMember
    @Transactional(readOnly = true)
    public List<SwapRequestResponse> getSwapRequests(UUID householdId, UUID choreId, SwapRequestStatus status) {
        requireChoreInHousehold(householdId, choreId);
        if (status == null) {
            return repository.findByChoreId(choreId).stream()
                    .map(responseMapper::toResponse)
                    .toList();
        }
        return repository.findByChoreIdAndStatus(choreId, status).stream()
                .map(responseMapper::toResponse)
                .toList();
    }

    @Override
    @RequireMember
    @Transactional(readOnly = true)
    public SwapRequestResponse getSwapRequest(UUID householdId, UUID choreId, UUID requestId) {
        requireChoreInHousehold(householdId, choreId);
        return responseMapper.toResponse(requireRequestOfChore(choreId, requestId));
    }

    @Override
    @RequireMember
    @Transactional(readOnly = true)
    public SwapRequestSummaryResponse getSummary(UUID householdId, UUID choreId) {
        requireChoreInHousehold(householdId, choreId);
        Map<SwapRequestStatus, Long> byStatus = repository.countGroupedByStatus(choreId);
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        return new SwapRequestSummaryResponse(choreId, total, byStatus);
    }

    @Override
    @RequireMember
    @Transactional
    @AuditAction(action = "CREATE_SWAP_REQUEST")
    public SwapRequestResponse createSwapRequest(UUID householdId, UUID choreId, SwapRequestRequest request) {
        requireChoreInHousehold(householdId, choreId);
        UUID initiatorId = currentUserProvider.getUserId();
        UUID receiverId = request.receiverUserId();
        SwapType swapType = request.swapType();

        if (initiatorId.equals(receiverId)) {
            throw new InvalidSwapRequestRecipientException(receiverId, choreId);
        }
        if (!choreClient.isParticipant(choreId, initiatorId)) {
            throw new NotChoreParticipantException(initiatorId, choreId);
        }
        if (!choreClient.isParticipant(choreId, receiverId)) {
            throw new NotChoreParticipantException(receiverId, choreId);
        }
        Integer cycleNumber = resolveCycleNumber(choreId, swapType, request.cycleNumber());

        // Дубль шукається в обидва боки пари: A→B і B→A для того самого типу й циклу — один запит.
        if (repository.existsPending(choreId, initiatorId, receiverId, swapType, cycleNumber)) {
            throw new DuplicateSwapRequestException(choreId, initiatorId, receiverId);
        }

        // Тимчасовий обмін має сенс лише тоді, коли відповідальним у своєму циклі є один із учасників.
        if (swapType == SwapType.TEMPORARY) {
            UUID baseResponsible = choreClient.baseResponsibleAtCycle(choreId, cycleNumber);
            if (!baseResponsible.equals(initiatorId) && !baseResponsible.equals(receiverId)) {
                throw new SwapHasNoEffectInCycleException(choreId, cycleNumber, baseResponsible);
            }
        }

        // Ідентифікатор генерує застосунок; версія нового запиту — null (новий об'єкт).
        SwapRequest saved = repository.save(new SwapRequest(
                UUID.randomUUID(),
                choreId,
                initiatorId,
                receiverId,
                SwapRequestStatus.PENDING,
                swapType,
                cycleNumber,
                clock.instant(), null));

        log.info("Swap request created: requestId={}, choreId={}, initiatorId={}, receiverId={}, swapType={}",
                saved.id(), choreId, initiatorId, receiverId, swapType);
        return responseMapper.toResponse(saved);
    }

    @Override
    @RequireMember
    @Transactional
    @AuditAction(action = "UPDATE_SWAP_REQUEST")
    public SwapRequestResponse updateSwapRequest(UUID householdId,
                                                 UUID choreId,
                                                 UUID requestId,
                                                 SwapRequestUpdateRequest request) {
        requireChoreInHousehold(householdId, choreId);
        UUID currentUserId = currentUserProvider.getUserId();

        SwapRequest existing = requireRequestOfChore(choreId, requestId);
        requireInitiator(existing, currentUserId);
        requirePending(existing);

        Integer cycleNumber = resolveCycleNumber(choreId, request.swapType(), request.cycleNumber());

        SwapRequest updated = repository.update(new SwapRequest(
                existing.id(),
                existing.choreId(),
                existing.initiatorUserId(),
                existing.receiverUserId(),
                existing.status(),
                request.swapType(),
                cycleNumber,
                existing.createdAt(), existing.version()));

        log.info("Swap request updated: requestId={}, choreId={}, by={}, swapType={}, cycleNumber={}",
                requestId, choreId, currentUserId, request.swapType(), cycleNumber);
        return responseMapper.toResponse(updated);
    }

    @Override
    @RequireMember
    @Transactional
    @AuditAction(action = "RESPOND_SWAP_REQUEST")
    public SwapRequestResponse respondToSwapRequest(UUID householdId,
                                                    UUID choreId,
                                                    UUID requestId,
                                                    SwapRequestStatusRequest request) {
        requireChoreInHousehold(householdId, choreId);
        UUID currentUserId = currentUserProvider.getUserId();

        SwapRequest existing = requireRequestOfChore(choreId, requestId);

        if (!existing.receiverUserId().equals(currentUserId)) {
            throw new NotSwapRequestReceiverException(currentUserId, requestId);
        }

        SwapRequestStatus currentStatus = existing.status();
        SwapRequestStatus targetStatus = request.status();
        if (!currentStatus.canTransitionTo(targetStatus)) {
            throw new InvalidSwapRequestStatusException(requestId, currentStatus, targetStatus);
        }

        if (targetStatus == SwapRequestStatus.ACCEPTED) {
            validateStillParticipants(choreId, existing);
            validateAcceptable(choreId, existing);
        }

        SwapRequest updated = repository.update(new SwapRequest(
                existing.id(),
                existing.choreId(),
                existing.initiatorUserId(),
                existing.receiverUserId(),
                targetStatus,
                existing.swapType(),
                existing.cycleNumber(),
                existing.createdAt(), existing.version()));

        log.info("Swap request {}: requestId={}, choreId={}, by={}",
                targetStatus, requestId, choreId, currentUserId);

        if (updated.status() == SwapRequestStatus.ACCEPTED) {
            eventPublisher.publishEvent(new TurnSwapRequestedEvent(
                    updated.choreId(),
                    updated.initiatorUserId(),
                    updated.receiverUserId(),
                    updated.swapType(),
                    updated.cycleNumber()));
        }

        return responseMapper.toResponse(updated);
    }

    @Override
    @RequireMember
    @Transactional
    @AuditAction(action = "DELETE_SWAP_REQUEST")
    public void deleteSwapRequest(UUID householdId, UUID choreId, UUID requestId) {
        requireChoreInHousehold(householdId, choreId);
        UUID currentUserId = currentUserProvider.getUserId();

        SwapRequest existing = requireRequestOfChore(choreId, requestId);
        requireInitiator(existing, currentUserId);
        requirePending(existing);

        repository.deleteById(existing.id());
        log.info("Swap request deleted: requestId={}, choreId={}, by={}", requestId, choreId, currentUserId);
    }

    private void requireChoreInHousehold(UUID householdId, UUID choreId) {
        if (!choreClient.householdIdOf(choreId).map(householdId::equals).orElse(false)) {
            throw ResourceNotFoundException.of("chore", choreId);
        }
    }

    private SwapRequest requireRequestOfChore(UUID choreId, UUID requestId) {
        SwapRequest existing = repository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("SWAP_REQUEST_NOT_FOUND", "Swap request not found: " + requestId));
        if (!existing.choreId().equals(choreId)) {
            throw new ResourceNotFoundException("SWAP_REQUEST_NOT_FOUND", "Swap request not found: " + requestId);
        }
        return existing;
    }

    private void requireInitiator(SwapRequest request, UUID userId) {
        if (!request.initiatorUserId().equals(userId)) {
            throw new NotSwapRequestInitiatorException(userId, request.id());
        }
    }

    private void requirePending(SwapRequest request) {
        if (request.status() != SwapRequestStatus.PENDING) {
            throw new SwapRequestNotEditableException(request.id(), request.status());
        }
    }

    private Integer resolveCycleNumber(UUID choreId, SwapType swapType, Integer requested) {
        if (swapType != SwapType.TEMPORARY) {
            return null;
        }
        if (requested == null) {
            throw InvalidCycleNumberException.missing();
        }

        int current = choreClient.currentCycleNumber(choreId);
        if (requested <= current) {
            throw InvalidCycleNumberException.inPast(requested, current);
        }
        if (requested > current + MAX_CYCLE_LOOKAHEAD) {
            throw InvalidCycleNumberException.tooFar(requested, MAX_CYCLE_LOOKAHEAD, current);
        }
        return requested;
    }

    private void validateStillParticipants(UUID choreId, SwapRequest existing) {
        if (!choreClient.isParticipant(choreId, existing.initiatorUserId())
                || !choreClient.isParticipant(choreId, existing.receiverUserId())) {
            throw new NotInSameGroupException();
        }
    }

    /**
     * Перевірки, які стосуються лише рішення {@code ACCEPTED}: чи обмін ще має сенс на момент
     * прийняття. Виконуються до зміни статусу, щоб відмова не лишала запит у стані {@code PENDING}.
     */
    private void validateAcceptable(UUID choreId, SwapRequest existing) {
        if (existing.swapType() == SwapType.TEMPORARY) {
            validateTemporaryAcceptance(choreId, existing);
            return;
        }
        validatePermanentAcceptance(choreId, existing);
    }

    /**
     * Тимчасовий обмін приймається лише для циклу, який ще не настав: інакше він не змінив би
     * відповідального, а лише залишив би запис у БД. Другий обмін того самого циклу з тим самим
     * учасником відхиляється як конфліктний.
     */
    private void validateTemporaryAcceptance(UUID choreId, SwapRequest existing) {
        int currentCycle = choreClient.currentCycleNumber(choreId);
        int cycleNumber = existing.cycleNumber();
        if (cycleNumber <= currentCycle) {
            throw InvalidCycleNumberException.inPast(cycleNumber, currentCycle);
        }
        if (choreClient.hasScheduledSwapInvolving(choreId, cycleNumber,
                Set.of(existing.initiatorUserId(), existing.receiverUserId()))) {
            throw new SwapConflictsWithScheduledSwapException(choreId, cycleNumber);
        }
    }

    /**
     * Постійний обмін змінює відповідального негайно, тому він не приймається, поки в поточному
     * циклі є непідтверджене виконання, у якому брав участь відповідальний.
     */
    private void validatePermanentAcceptance(UUID choreId, SwapRequest existing) {
        if (!choreClient.hasPendingCompletionInCurrentCycle(choreId)) {
            return;
        }
        int currentCycle = choreClient.currentCycleNumber(choreId);
        UUID baseResponsible = choreClient.baseResponsibleAtCycle(choreId, currentCycle);
        UUID effectiveResponsible = choreClient.currentResponsible(choreId).orElse(null);
        if (involvesUser(existing, baseResponsible) || involvesUser(existing, effectiveResponsible)) {
            throw new SwapBlockedByPendingCompletionException(choreId);
        }
    }

    private static boolean involvesUser(SwapRequest request, UUID userId) {
        return userId != null
                && (userId.equals(request.initiatorUserId()) || userId.equals(request.receiverUserId()));
    }
}