package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.household.RequireMember;
import genius.project.orchestrate.chore.ChoreStatisticsService;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}/statistics")
class ChoreStatisticsWebController {

    static final String STATISTICS_VIEW = "chores/statistics";
    static final ZoneId ZONE = ZoneId.of("Europe/Kyiv");
    static final String ALL_TIME = "all";

    private final ChoreStatisticsService choreStatisticsService;
    private final Clock clock;

    ChoreStatisticsWebController(ChoreStatisticsService choreStatisticsService, Clock clock) {
        this.choreStatisticsService = choreStatisticsService;
        this.clock = clock;
    }

    @GetMapping
    @RequireMember
    public String showStatistics(@PathVariable UUID householdId,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          @RequestParam(required = false) String period,
                          Model model) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        boolean allTime = ALL_TIME.equals(period);
        LocalDate periodFrom = from != null ? from : today.withDayOfMonth(1);
        LocalDate periodTo = allTime || to == null ? today : to;
        model.addAttribute("householdId", householdId);
        model.addAttribute("allTime", allTime);
        model.addAttribute("presets", presets(today));
        try {
            ChoreStatisticsDto statistics = allTime
                    ? choreStatisticsService.allTimeStatistics(householdId,
                            periodTo.plusDays(1).atStartOfDay(ZONE).toInstant())
                    : choreStatisticsService.statistics(householdId,
                            periodFrom.atStartOfDay(ZONE).toInstant(),
                            periodTo.plusDays(1).atStartOfDay(ZONE).toInstant());
            if (allTime) {
                periodFrom = LocalDate.ofInstant(statistics.from(), ZONE);
            }
            model.addAttribute("members", statistics.members().stream()
                    .sorted(Comparator.comparingLong(ChoreStatisticsDto.MemberStatistics::loadPoints)
                            .thenComparingLong(ChoreStatisticsDto.MemberStatistics::totalCount)
                            .reversed())
                    .toList());
            model.addAttribute("total", statistics.members().stream()
                    .mapToLong(ChoreStatisticsDto.MemberStatistics::totalCount)
                    .sum());
            model.addAttribute("totalPoints", statistics.members().stream()
                    .mapToLong(ChoreStatisticsDto.MemberStatistics::loadPoints)
                    .sum());
        } catch (ValidationException ex) {
            model.addAttribute("errorMessage", WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.INVALID_INPUT));
            model.addAttribute("members", List.of());
            model.addAttribute("total", 0L);
            model.addAttribute("totalPoints", 0L);
        }
        model.addAttribute("from", periodFrom);
        model.addAttribute("to", periodTo);
        return STATISTICS_VIEW;
    }

    static List<PeriodPreset> presets(LocalDate today) {
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate previousMonthStart = monthStart.minusMonths(1);
        return List.of(
                new PeriodPreset("Цей місяць", monthStart, today),
                new PeriodPreset("Минулий місяць", previousMonthStart, monthStart.minusDays(1)),
                new PeriodPreset("Останні 7 днів", today.minusDays(6), today),
                new PeriodPreset("Останні 30 днів", today.minusDays(29), today),
                new PeriodPreset("Цей рік", today.withDayOfYear(1), today));
    }

    record PeriodPreset(String label, LocalDate from, LocalDate to) {
    }
}
