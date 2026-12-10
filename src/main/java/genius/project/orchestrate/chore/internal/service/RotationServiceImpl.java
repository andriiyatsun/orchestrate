package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.RotationSchedule;
import genius.project.orchestrate.chore.internal.domain.ScheduledSwap;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.exception.UnsupportedSwapTypeException;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.chore.internal.service.strategy.SwapOutcome;
import genius.project.orchestrate.chore.internal.service.strategy.SwapStrategy;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Реалізація керування ротацією відповідальних за обов'язок.
 * <p>Тримає базовий порядок учасників ({@code baseOrder}), поточний індекс і номер циклу та делегує
 * обміни стратегіям {@link SwapStrategy} за {@link SwapType}.
 * <p>Тимчасові обміни не змінюють базовий порядок: вони лежать у {@code scheduled_swaps} і
 * застосовуються лише до відповідального свого циклу, тому кожен читацький метод повертає
 * відповідального, обчисленого через {@link RotationSchedule#responsibleWith(List)}.
 */
@Service
class RotationServiceImpl implements RotationService {

    private static final String ROTATION_SCHEDULE = "rotationSchedule";

    private final RotationRepository rotationRepository;
    private final ScheduledSwapRepository scheduledSwapRepository;
    private final ChoreRepository choreRepository;
    private final Clock clock;
    private final Map<SwapType, SwapStrategy> strategies;
    private final UserClient userClient;
    private final ChoreHouseholdIndex householdIndex;

    RotationServiceImpl(RotationRepository rotationRepository,
                        ScheduledSwapRepository scheduledSwapRepository,
                        ChoreRepository choreRepository,
                        Clock clock,
                        List<SwapStrategy> strategies,
                        UserClient userClient,
                        ChoreHouseholdIndex householdIndex) {
        this.rotationRepository = rotationRepository;
        this.scheduledSwapRepository = scheduledSwapRepository;
        this.choreRepository = choreRepository;
        this.clock = clock;
        this.userClient = userClient;
        this.householdIndex = householdIndex;
        this.strategies = strategies.stream()
                .collect(Collectors.toMap(SwapStrategy::getSwapType, Function.identity()));
    }

    @Override
    public Optional<RotationScheduleResponse> getSchedule(UUID choreId) {
        return rotationRepository.findByChoreId(choreId).map(this::toResponse);
    }

    @Override
    @RequireMember
    public Optional<RotationScheduleResponse> getScheduleInHousehold(UUID householdId, UUID choreId) {
        householdIndex.householdIdOf(choreId)
                .filter(householdId::equals)
                .orElseThrow(() -> ResourceNotFoundException.of("chore", choreId));
        return getSchedule(choreId);
    }

    @Override
    public Optional<AssignmentResponse> getCurrentAssignment(UUID choreId) {
        return rotationRepository.findByChoreId(choreId)
                .map(this::toAssignment);
    }

    @Override
    public Optional<UUID> currentResponsible(UUID choreId) {
        return rotationRepository.findByChoreId(choreId)
                .filter(schedule -> !schedule.isEmpty())
                .map(this::responsible);
    }

    @Override
    public Optional<UUID> baseResponsibleAtCycle(UUID choreId, int cycleNumber) {
        return rotationRepository.findByChoreId(choreId)
                .filter(schedule -> !schedule.isEmpty())
                .map(schedule -> schedule.baseResponsibleAtCycle(cycleNumber));
    }

    @Override
    public boolean isEmpty(UUID choreId) {
        return rotationRepository.findByChoreId(choreId)
                .map(RotationSchedule::isEmpty)
                .orElse(true);
    }

    /**
     * Змінює порядок ротації згідно зі стратегією обміну.
     * <p>Виконується в транзакції виклику (для прийняття обміну — у транзакції зміни статусу
     * запиту через синхронний слухач {@code TurnSwapRequestedEventListener}). Виняток стратегії
     * відкочує всю операцію.
     */
    @Override
    @Transactional
    public void swap(UUID choreId, UUID fromUserId, UUID toUserId,
                     SwapType swapType, Integer cycleNumber) {
        RotationSchedule current = rotationRepository.findByChoreId(choreId)
                .orElseThrow(() -> ResourceNotFoundException.of(ROTATION_SCHEDULE, choreId));

        SwapStrategy strategy = strategies.get(swapType);
        if (strategy == null) {
            throw new UnsupportedSwapTypeException(swapType);
        }

        SwapOutcome outcome = strategy.execute(current, fromUserId, toUserId, cycleNumber);
        apply(outcome);
    }

    /**
     * Додає учасника в кінець порядку ротації. Порожня ротація починає новий цикл.
     * <p>Виконується в одній транзакції: конфлікт версій відкочує весь виклик.
     */
    @Override
    @Transactional
    public RotationScheduleResponse addParticipant(UUID choreId, UUID userId) {
        RotationSchedule current = rotationRepository.findByChoreId(choreId)
                .orElseGet(() -> new RotationSchedule(
                        choreId, new ArrayList<>(), 0, 0, clock.instant(), null));

        boolean wasEmpty = current.baseOrder().isEmpty();
        List<UUID> newOrder = new ArrayList<>(current.baseOrder());
        newOrder.add(userId);

        int newIndex = wasEmpty ? 0 : current.currentIndex();
        int newCycle = wasEmpty ? current.currentCycleNumber() + 1 : current.currentCycleNumber();
        Instant newCycleStartedAt = wasEmpty ? clock.instant() : current.cycleStartedAt();

        RotationSchedule saved = rotationRepository.save(new RotationSchedule(
                choreId, newOrder, newIndex, newCycle, newCycleStartedAt, current.version()));
        return toResponse(saved);
    }

    /**
     * Видаляє учасника з порядку ротації; якщо він був поточним відповідальним, починається
     * новий цикл.
     * <p>Виконується в одній транзакції: конфлікт версій відкочує весь виклик.
     */
    @Override
    @Transactional
    public RotationScheduleResponse removeParticipant(UUID choreId, UUID userId) {
        RotationSchedule current = rotationRepository.findByChoreId(choreId)
                .orElseThrow(() -> ResourceNotFoundException.of(ROTATION_SCHEDULE, choreId));

        List<UUID> newOrder = new ArrayList<>(current.baseOrder());
        int removedIndex = newOrder.indexOf(userId);
        if (removedIndex < 0) {
            throw ResourceNotFoundException.of("participant", userId);
        }
        newOrder.remove(removedIndex);

        if (newOrder.isEmpty()) {
            return toResponse(rotationRepository.save(new RotationSchedule(
                    choreId, newOrder, 0, current.currentCycleNumber(), current.cycleStartedAt(), current.version())));
        }

        int newIndex = current.currentIndex();
        int newCycle = current.currentCycleNumber();
        Instant newCycleStartedAt = current.cycleStartedAt();

        if (removedIndex < newIndex) {
            newIndex = newIndex - 1;
        } else if (removedIndex == newIndex) {
            if (newIndex >= newOrder.size()) newIndex = 0;
            newCycle = current.currentCycleNumber() + 1;
            newCycleStartedAt = clock.instant();
        }

        return toResponse(rotationRepository.save(new RotationSchedule(
                choreId, newOrder, newIndex, newCycle, newCycleStartedAt, current.version())));
    }

    /**
     * Переходить до наступного учасника й нового циклу.
     * <p>Базовий порядок не змінюється: тимчасові обміни лишаються записами {@code scheduled_swaps}
     * і діють лише у своєму циклі. Записи поточного циклу зберігаються, доки цикл триває, тому
     * {@code deleteExpired} викликається з номером поточного циклу.
     * <p>Виконується в одній транзакції разом зі зміною виконання, що її викликала, тому конфлікт
     * версій відкочує весь виклик і ротація не просувається двічі.
     */
    @Override
    @Transactional
    public RotationScheduleResponse advance(UUID choreId) {
        RotationSchedule current = rotationRepository.findByChoreId(choreId)
                .orElseThrow(() -> ResourceNotFoundException.of(ROTATION_SCHEDULE, choreId));

        if (current.isEmpty()) {
            return toResponse(current);
        }

        RotationSchedule saved = rotationRepository.save(current.advanced(clock.instant()));
        scheduledSwapRepository.deleteExpired(choreId, saved.currentCycleNumber());

        return toResponse(saved);
    }

    private void apply(SwapOutcome outcome) {
        switch (outcome) {
            case SwapOutcome.ApplyNow(var schedule) -> rotationRepository.save(schedule);
            case SwapOutcome.ScheduleForCycle(var scheduled) -> scheduledSwapRepository.save(scheduled);
        }
    }

    /** Відповідальний за поточний цикл з урахуванням тимчасових обмінів цього циклу. */
    private UUID responsible(RotationSchedule schedule) {
        return schedule.responsibleWith(scheduledSwapsForCurrentCycle(schedule));
    }

    private List<ScheduledSwap> scheduledSwapsForCurrentCycle(RotationSchedule schedule) {
        return scheduledSwapRepository.findByChoreIdAndCycleNumber(
                schedule.choreId(), schedule.currentCycleNumber());
    }

    private RotationScheduleResponse toResponse(RotationSchedule schedule) {
        return RotationScheduleResponse.from(schedule,
                schedule.isEmpty() ? null : responsible(schedule),
                userClient.displayNamesOf(schedule.baseOrder()));
    }

    /**
     * Призначення з дедлайном циклу: початок циклу + періодичність обов'язку. Дедлайн не змінює
     * відповідального — він лише показує, що цикл прострочений.
     */
    private AssignmentResponse toAssignment(RotationSchedule schedule) {
        if (schedule.isEmpty()) {
            return AssignmentResponse.from(schedule, null, null, false);
        }
        Instant dueAt = dueAtOf(schedule);
        boolean overdue = dueAt != null && clock.instant().isAfter(dueAt);
        UUID responsibleId = responsible(schedule);
        UserSummary responsible = UserSummary.of(responsibleId, userClient.displayNamesOf(List.of(responsibleId)));
        return AssignmentResponse.from(schedule, responsible, dueAt, overdue);
    }

    /**
     * Дедлайн поточного циклу: {@code cycleStartedAt + recurrenceDays}. Якщо періодичності або початку
     * циклу немає, дедлайну теж немає.
     */
    private Instant dueAtOf(RotationSchedule schedule) {
        if (schedule.cycleStartedAt() == null) {
            return null;
        }
        return choreRepository.findById(schedule.choreId())
                .map(Chore::recurrenceDays)
                .map(days -> schedule.cycleStartedAt().plus(days, ChronoUnit.DAYS))
                .orElse(null);
    }
}