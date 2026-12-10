package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreStatisticsService;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.ChoreCount;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.MemberStatistics;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository.CompletionCount;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Статистика виконань за період.
 * <p>Дані беруться одним агрегатним запитом до `chore_completions`; назви обов'язків — одним запитом
 * до `chores`; мешканці — з модуля {@code household}. Тому на весь запит припадає стала кількість
 * запитів до БД, а не по одному на мешканця.
 */
@Service
public class ChoreStatisticsServiceImpl implements ChoreStatisticsService {

    private static final Logger log = LoggerFactory.getLogger(ChoreStatisticsServiceImpl.class);

    private final ChoreCompletionRepository completionRepository;
    private final ChoreRepository choreRepository;
    private final HouseholdClient householdClient;
    private final UserClient userClient;

    public ChoreStatisticsServiceImpl(ChoreCompletionRepository completionRepository,
                                      ChoreRepository choreRepository,
                                      HouseholdClient householdClient,
                                      UserClient userClient) {
        this.completionRepository = completionRepository;
        this.choreRepository = choreRepository;
        this.householdClient = householdClient;
        this.userClient = userClient;
    }

    @Override
    public ChoreStatisticsDto statistics(UUID householdId, Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new ValidationException("INVALID_PERIOD",
                    "'from' must be earlier than 'to'.");
        }

        Map<UUID, String> choreNames = choreRepository.findAllByHouseholdId(householdId).stream()
                .collect(Collectors.toMap(Chore::id, Chore::name));
        List<CompletionCount> counts = completionRepository.countByHouseholdAndPeriod(householdId, from, to);

        List<UUID> memberIds = householdClient.memberIdsOf(householdId);
        Map<UUID, String> displayNames = userClient.displayNamesOf(memberIds);
        List<MemberStatistics> members = memberIds.stream()
                .sorted()
                .map(userId -> toMemberStatistics(UserSummary.of(userId, displayNames), counts, choreNames))
                .toList();

        log.info("Statistics computed: householdId={}, members={}, countedRows={}",
                householdId, members.size(), counts.size());
        return new ChoreStatisticsDto(from, to, members);
    }

    @Override
    public ChoreStatisticsDto allTimeStatistics(UUID householdId, Instant to) {
        Instant fallback = to.minus(Duration.ofDays(1));
        Instant from = choreRepository.findAllByHouseholdId(householdId).stream()
                .map(Chore::createdAt)
                .min(Comparator.naturalOrder())
                .filter(first -> first.isBefore(fallback))
                .orElse(fallback);
        return statistics(householdId, from, to);
    }

    private MemberStatistics toMemberStatistics(UserSummary member,
                                                List<CompletionCount> counts,
                                                Map<UUID, String> choreNames) {
        List<ChoreCount> byChore = counts.stream()
                .filter(count -> count.userId().equals(member.id()))
                .map(count -> new ChoreCount(
                        count.choreId(),
                        choreNames.getOrDefault(count.choreId(), ""),
                        count.count()))
                .sorted(Comparator.comparing(ChoreCount::choreId))
                .toList();
        long total = byChore.stream().mapToLong(ChoreCount::count).sum();
        return new MemberStatistics(member, total, byChore);
    }

}