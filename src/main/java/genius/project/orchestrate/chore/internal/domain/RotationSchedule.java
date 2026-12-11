package genius.project.orchestrate.chore.internal.domain;

import genius.project.orchestrate.chore.exception.SameUserSwapException;
import genius.project.orchestrate.chore.exception.UserNotInRotationException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Стан ротації обов'язку: порядок учасників, поточний відповідальний і номер циклу.
 * <p>{@code baseOrder} — базовий порядок учасників. Його змінює лише постійний обмін: тимчасовий
 * обмін зберігається окремо (таблиця {@code scheduled_swaps}) і впливає тільки на відповідального
 * в конкретному циклі, тому базовий порядок лишається незмінним.
 * <p>{@code version} — версія для оптимістичного блокування, прочитана з БД; {@code null} означає
 * новий розклад. Копії наявного розкладу ({@link #advanced()}, {@link #swapParticipants})
 * зберігають версію прочитаного об'єкта, щоб запис перевірив, що його ніхто не змінив.
 */
public record RotationSchedule(
        UUID choreId,
        List<UUID> baseOrder,
        int currentIndex,
        int currentCycleNumber,
        Instant cycleStartedAt,
        Long version) {

    public RotationSchedule {
        Objects.requireNonNull(choreId, "choreId");
        Objects.requireNonNull(cycleStartedAt, "cycleStartedAt");
        baseOrder = List.copyOf(baseOrder);
    }

    public boolean isEmpty() {
        return baseOrder.isEmpty();
    }

    /** Відповідальний за базовим порядком, без урахування тимчасових обмінів поточного циклу. */
    public UUID currentResponsible() {
        if (isEmpty()) {
            throw new IllegalStateException("Empty rotation has no responsible");
        }
        return baseOrder.get(currentIndex);
    }

    /**
     * Відповідальний з урахуванням тимчасових обмінів цього циклу.
     * <p>Застосовується перший обмін, який замінює базового відповідального, якщо заміна справді
     * є учасником групи. Незбіжні обміни вже відсікаються під час створення й прийняття запиту,
     * тому тут достатньо першого збігу.
     *
     * @param swapsForCurrentCycle записи {@code scheduled_swaps} саме цього циклу
     */
    public UUID responsibleWith(List<ScheduledSwap> swapsForCurrentCycle) {
        return responsibleAtCycle(currentCycleNumber, swapsForCurrentCycle);
    }

    public UUID responsibleAtCycle(int cycleNumber, List<ScheduledSwap> swapsForCycle) {
        UUID base = baseResponsibleAtCycle(cycleNumber);
        for (ScheduledSwap swap : swapsForCycle) {
            UUID replacement = null;
            if (swap.fromUserId().equals(base)) {
                replacement = swap.toUserId();
            } else if (swap.toUserId().equals(base)) {
                replacement = swap.fromUserId();
            }
            if (replacement != null && baseOrder.contains(replacement)) {
                return replacement;
            }
        }
        return base;
    }

    /**
     * Відповідальний за базовим порядком у вказаному циклі без зміни самого розкладу.
     * <p>Використовується, щоб відсіяти тимчасовий обмін, який нічого не змінить.
     *
     * @param cycleNumber номер циклу; може бути як більшим, так і меншим за поточний
     */
    public UUID baseResponsibleAtCycle(int cycleNumber) {
        if (isEmpty()) {
            throw new IllegalStateException("Empty rotation has no responsible");
        }
        int offset = cycleNumber - currentCycleNumber;
        return baseOrder.get(Math.floorMod(currentIndex + offset, baseOrder.size()));
    }

    /**
     * Наступний цикл: індекс зсувається на одного учасника, номер циклу зростає.
     * <p>Момент початку циклу передається ззовні: домен не читає системний час.
     */
    public RotationSchedule advanced(Instant now) {
        if (isEmpty()) {
            return this;
        }
        int nextIndex = (currentIndex + 1) % baseOrder.size();
        return new RotationSchedule(choreId, baseOrder, nextIndex,
                currentCycleNumber + 1, now, version);
    }

    /**
     * Постійний обмін двох учасників у базовому порядку.
     * <p>{@code currentIndex} не змінюється: відповідальність переходить до іншого учасника
     * негайно, у тому самому циклі, а не «їде» за попереднім відповідальним.
     */
    public RotationSchedule swapParticipants(UUID a, UUID b) {
        if (a.equals(b)) {
            throw new SameUserSwapException(a);
        }
        int indexA = baseOrder.indexOf(a);
        int indexB = baseOrder.indexOf(b);
        if (indexA < 0) throw new UserNotInRotationException(a);
        if (indexB < 0) throw new UserNotInRotationException(b);

        List<UUID> newOrder = new ArrayList<>(baseOrder);
        newOrder.set(indexA, b);
        newOrder.set(indexB, a);

        return new RotationSchedule(choreId, newOrder, currentIndex,
                currentCycleNumber, cycleStartedAt, version);
    }
}