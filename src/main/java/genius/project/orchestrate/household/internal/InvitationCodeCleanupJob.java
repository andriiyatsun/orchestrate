package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Component
public class InvitationCodeCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(InvitationCodeCleanupJob.class);

    private final InvitationCodeRepository invitationCodeRepository;
    private final Clock clock;
    private final Duration retention;

    public InvitationCodeCleanupJob(InvitationCodeRepository invitationCodeRepository,
                                    Clock clock,
                                    @Value("${orchestrate.scheduling.invitation-cleanup.retention:PT24H}")
                                    Duration retention) {
        this.invitationCodeRepository = invitationCodeRepository;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${orchestrate.scheduling.invitation-cleanup.cron:0 */10 * * * *}")
    @SchedulerLock(name = "InvitationCodeCleanup", lockAtLeastFor = "PT1M", lockAtMostFor = "PT9M")
    public void purgeExpiredInvitationCodes() {
        Instant cutoff = clock.instant().minus(retention);
        int removed = invitationCodeRepository.deleteExpiredBefore(cutoff);
        log.info("Invitation code cleanup finished: removed={}, cutoff={}", removed, cutoff);
    }
}
