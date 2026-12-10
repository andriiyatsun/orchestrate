package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;

import java.time.Instant;
import java.util.UUID;

/** Статистика виконань за період: агрегатні запити, без завантаження окремих виконань. */
public interface ChoreStatisticsService {

    /**
     * Статистика дому за період {@code from} (включно) — {@code to} (виключно).
     *
     * @throws genius.project.orchestrate.common.exception.ValidationException якщо {@code from} не раніше {@code to}
     */
    ChoreStatisticsDto statistics(UUID householdId, Instant from, Instant to);

    ChoreStatisticsDto allTimeStatistics(UUID householdId, Instant to);
}