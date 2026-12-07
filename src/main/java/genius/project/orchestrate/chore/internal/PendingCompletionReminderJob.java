package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository.OverdueCompletion;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.starter.notification.NotificationPublisher;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
class PendingCompletionReminderJob {

    static final String TOPIC = "chore.pending-completions";

    private static final Logger log = LoggerFactory.getLogger(PendingCompletionReminderJob.class);

    private final ChoreCompletionRepository completionRepository;
    private final HouseholdClient householdClient;
    private final NotificationPublisher notificationPublisher;
    private final Clock clock;
    private final Duration threshold;

    PendingCompletionReminderJob(ChoreCompletionRepository completionRepository,
                                 HouseholdClient householdClient,
                                 NotificationPublisher notificationPublisher,
                                 Clock clock,
                                 @Value("${orchestrate.scheduling.pending-completion-reminder.threshold:PT24H}")
                                 Duration threshold) {
        this.completionRepository = completionRepository;
        this.householdClient = householdClient;
        this.notificationPublisher = notificationPublisher;
        this.clock = clock;
        this.threshold = threshold;
    }

    @Scheduled(fixedDelayString = "${orchestrate.scheduling.pending-completion-reminder.interval:PT30M}")
    @SchedulerLock(name = "PendingCompletionReminder", lockAtLeastFor = "PT1M", lockAtMostFor = "PT9M")
    public void remindPendingCompletions() {
        Instant cutoff = clock.instant().minus(threshold);
        Map<UUID, List<OverdueCompletion>> byHousehold = completionRepository.findPendingCompletedBefore(cutoff)
                .stream()
                .collect(Collectors.groupingBy(OverdueCompletion::householdId));
        byHousehold.forEach(this::remind);
        log.info("Pending completion reminder finished: households={}, cutoff={}", byHousehold.size(), cutoff);
    }

    private void remind(UUID householdId, List<OverdueCompletion> overdue) {
        List<UUID> recipients = householdClient.memberIdsOf(householdId).stream()
                .filter(userId -> householdClient.hasPermission(
                        householdId, userId, MembershipPermission.CONFIRM_COMPLETIONS))
                .filter(userId -> overdue.stream()
                        .anyMatch(completion -> !completion.completedByUserId().equals(userId)))
                .toList();
        if (recipients.isEmpty()) {
            log.warn("No member can confirm pending completions: householdId={}, count={}",
                    householdId, overdue.size());
            return;
        }
        Instant oldest = overdue.stream()
                .map(OverdueCompletion::completedAt)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        notificationPublisher.publish(
                TOPIC,
                overdue.size() + " chore completions are waiting for confirmation",
                Map.of(
                        "householdId", householdId,
                        "recipientUserIds", recipients,
                        "count", overdue.size(),
                        "oldestCompletedAt", oldest.toString()));
    }
}
