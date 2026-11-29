package genius.project.orchestrate.chore.internal;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Нагадування про виконання обов'язків, які чекають підтвердження довше порогу.
 * Лише читає дані (ідемпотентно): записує кількість у лог і нічого не змінює.
 */
@Component
public class PendingCompletionReminderJob {

    private static final Logger log = LoggerFactory.getLogger(PendingCompletionReminderJob.class);

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration threshold;

    public PendingCompletionReminderJob(JdbcClient jdbc,
                                        Clock clock,
                                        @Value("${orchestrate.scheduling.pending-completion-reminder.threshold:PT24H}")
                                        Duration threshold) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.threshold = threshold;
    }

    @Scheduled(fixedDelayString = "${orchestrate.scheduling.pending-completion-reminder.interval:PT30M}")
    @SchedulerLock(name = "PendingCompletionReminder", lockAtLeastFor = "PT1M", lockAtMostFor = "PT9M")
    public void remindPendingCompletions() {
        Instant cutoff = clock.instant().minus(threshold);
        long pending = jdbc.sql("""
                        select count(*) from chore_completions
                        where status = 'PENDING' and completed_at < :cutoff
                        """)
                .param("cutoff", cutoff)
                .query(Long.class)
                .single();
        log.info("Pending completion reminder: awaiting confirmation longer than {} count={}, cutoff={}",
                threshold, pending, cutoff);
    }
}
