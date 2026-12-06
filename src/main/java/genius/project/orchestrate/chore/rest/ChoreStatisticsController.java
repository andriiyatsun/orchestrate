package genius.project.orchestrate.chore.rest;

import genius.project.orchestrate.chore.ChoreStatisticsService;

import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/**
 * Статистика виконань дому за період.
 * <p>Доступна лише мешканцю дому. Період обов'язковий: {@code from} включно, {@code to} виключно.
 */
@Tag(name = "Статистика", description = "Статистика виконань за період у розрізі мешканців і обов'язків")
@RestController
@RequestMapping("/api/v1/households/{householdId}/statistics")
public class ChoreStatisticsController {

    private final ChoreStatisticsService choreStatisticsService;

    public ChoreStatisticsController(ChoreStatisticsService choreStatisticsService) {
        this.choreStatisticsService = choreStatisticsService;
    }

    @Operation(summary = "Статистика виконань за період",
            description = "Враховуються лише підтверджені виконання та виконання без підтвердження; "
                    + "у відповіді всі поточні мешканці, навіть із нульовою кількістю.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Статистика обчислена"),
            @ApiResponse(responseCode = "400", description = "Некоректний період (INVALID_PERIOD) або параметр"),
            @ApiResponse(responseCode = "403", description = "Користувач не є мешканцем дому (ACCESS_DENIED)")
    })
    @PreAuthorize("@householdAccess.isMember(authentication, #householdId)")
    @GetMapping
    public ChoreStatisticsDto statistics(
            @Parameter(description = "Ідентифікатор домогосподарства",
                    example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
            @PathVariable UUID householdId,
            @Parameter(description = "Початок періоду включно", example = "2026-10-01T00:00:00Z")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @Parameter(description = "Кінець періоду виключно", example = "2026-11-01T00:00:00Z")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return choreStatisticsService.statistics(householdId, from, to);
    }
}