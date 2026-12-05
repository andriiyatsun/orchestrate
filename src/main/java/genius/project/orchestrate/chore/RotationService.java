package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.RotationScheduleResponse;

import java.util.Optional;
import java.util.UUID;

/**
 * Керування ротацією відповідальних за обов'язок.
 * <p>Читацькі методи повертають відповідального з урахуванням тимчасових обмінів поточного циклу:
 * тимчасовий обмін не змінює базовий порядок учасників.
 */
public interface RotationService {

    Optional<RotationScheduleResponse> getSchedule(UUID choreId);

    Optional<RotationScheduleResponse> getScheduleInHousehold(UUID householdId, UUID choreId);

    Optional<AssignmentResponse> getCurrentAssignment(UUID choreId);

    RotationScheduleResponse addParticipant(UUID choreId, UUID userId);

    RotationScheduleResponse removeParticipant(UUID choreId, UUID userId);

    RotationScheduleResponse advance(UUID choreId);

    void swap(UUID choreId, UUID fromUserId, UUID toUserId, SwapType swapType, Integer cycleNumber);

    Optional<UUID> currentResponsible(UUID choreId);

    /**
     * Відповідальний за базовим порядком у вказаному циклі, без урахування тимчасових обмінів.
     * <p>Порожній {@code Optional}, якщо розкладу або учасників немає.
     */
    Optional<UUID> baseResponsibleAtCycle(UUID choreId, int cycleNumber);

    boolean isEmpty(UUID choreId);
}