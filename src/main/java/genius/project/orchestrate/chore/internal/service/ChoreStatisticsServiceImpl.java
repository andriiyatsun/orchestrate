package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreStatisticsService;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.ChoreCount;
import genius.project.orchestrate.chore.dto.ChoreStatisticsDto.MemberStatistics;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.domain.ChoreWithParticipants;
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
import java.util.function.Function;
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

        List<ChoreWithParticipants> chores = choreRepository.findAllWithParticipants(householdId);
        Map<UUID, Chore> choresById = chores.stream()
                .map(ChoreWithParticipants::chore)
                .collect(Collectors.toMap(Chore::id, Function.identity()));
        List<CompletionCount> counts = completionRepository.countByHouseholdAndPeriod(householdId, from, to);

        List<UUID> memberIds = householdClient.memberIdsOf(householdId);
        Map<UUID, String> displayNames = userClient.displayNamesOf(memberIds);
        long householdPoints = counts.stream()
                .filter(count -> memberIds.contains(count.userId()))
                .mapToLong(count -> count.count() * weightOf(choresById.get(count.choreId())))
                .sum();
        List<MemberStatistics> members = memberIds.stream()
                .sorted()
                .map(userId -> toMemberStatistics(UserSummary.of(userId, displayNames), counts, chores,
                        choresById, householdPoints))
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
                                                List<ChoreWithParticipants> chores,
                                                Map<UUID, Chore> choresById,
                                                long householdPoints) {
        List<ChoreCount> byChore = counts.stream()
                .filter(count -> count.userId().equals(member.id()))
                .map(count -> {
                    Chore chore = choresById.get(count.choreId());
                    return new ChoreCount(
                            count.choreId(),
                            chore == null ? "" : chore.name(),
                            count.count(),
                            chore == null ? ChoreDifficulty.MEDIUM : chore.difficulty());
                })
                .sorted(Comparator.comparing(ChoreCount::choreId))
                .toList();
        long total = byChore.stream().mapToLong(ChoreCount::count).sum();
        long points = byChore.stream()
                .mapToLong(count -> count.count() * count.difficulty().weight())
                .sum();
        List<Chore> joined = chores.stream()
                .filter(chore -> chore.participants().stream()
                        .anyMatch(participant -> participant.userId().equals(member.id())))
                .map(ChoreWithParticipants::chore)
                .toList();
        int assignedLoad = joined.stream().mapToInt(ChoreStatisticsServiceImpl::weightOf).sum();
        int engagement = householdPoints == 0 ? 0 : (int) Math.round(points * 100.0 / householdPoints);
        return new MemberStatistics(member, total, byChore, joined.size(), assignedLoad, points, engagement);
    }

    private static int weightOf(Chore chore) {
        return chore == null ? ChoreDifficulty.MEDIUM.weight() : ChoreDifficulty.orDefault(chore.difficulty()).weight();
    }
}
