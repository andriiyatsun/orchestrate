package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Локальна задача планувальника: пише в лог кількість активних (ще не прострочених) кодів запрошення.
 * Без ShedLock: задача лише читає дані й має виконуватися на кожному інстансі окремо.
 */
@Component
@ConditionalOnProperty(name = "orchestrate.scheduling.demo.enabled", havingValue = "true", matchIfMissing = true)
public class ActiveInvitationCodesLogJob {

    private static final Logger log = LoggerFactory.getLogger(ActiveInvitationCodesLogJob.class);

    private final InvitationCodeRepository invitationCodeRepository;
    private final Clock clock;

    public ActiveInvitationCodesLogJob(InvitationCodeRepository invitationCodeRepository, Clock clock) {
        this.invitationCodeRepository = invitationCodeRepository;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${orchestrate.scheduling.active-invitation-log.initial-delay:PT10S}",
            fixedDelayString = "${orchestrate.scheduling.active-invitation-log.interval:PT1M}")
    public void logActiveInvitationCodes() {
        Instant now = clock.instant();
        long active = invitationCodeRepository.countActive(now);
        log.info("Active invitation codes: count={}, at={}", active, now);
    }
}
