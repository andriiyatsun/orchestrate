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

    public UUID currentResponsible() {
        if (isEmpty()) {
            throw new IllegalStateException("Empty rotation has no responsible");
        }
        return baseOrder.get(currentIndex);
    }

    public RotationSchedule advanced() {
        if (isEmpty()) {
            return this;
        }
        int nextIndex = (currentIndex + 1) % baseOrder.size();
        return new RotationSchedule(choreId, baseOrder, nextIndex,
                currentCycleNumber + 1, Instant.now(), version);
    }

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

        int newCurrentIndex = currentIndex;
        if (currentIndex == indexA) {
            newCurrentIndex = indexB;
        } else if (currentIndex == indexB) {
            newCurrentIndex = indexA;
        }

        return new RotationSchedule(choreId, newOrder, newCurrentIndex,
                currentCycleNumber, cycleStartedAt, version);
    }
}
