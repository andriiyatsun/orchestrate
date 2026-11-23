package genius.project.orchestrate.chore.internal;

import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ScheduledSwapCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ScheduledSwapCleanupJob.class);

    private final ScheduledSwapRepository scheduledSwapRepository;

    public ScheduledSwapCleanupJob(ScheduledSwapRepository scheduledSwapRepository) {
        this.scheduledSwapRepository = scheduledSwapRepository;
    }

    @Scheduled(cron = "${orchestrate.scheduling.scheduled-swap-cleanup.cron:0 */15 * * * *}")
    @SchedulerLock(name = "ScheduledSwapCleanup", lockAtLeastFor = "PT1M", lockAtMostFor = "PT14M")
    public void purgeExpiredScheduledSwaps() {
        int removed = scheduledSwapRepository.deleteAllExpired();
        log.info("Scheduled swap cleanup finished: removed={}", removed);
    }
}
