package genius.project.orchestrate.audit.internal;

import genius.project.orchestrate.audit.AuditExportService;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
class AuditExportSchedule {

    private static final Logger log = LoggerFactory.getLogger(AuditExportSchedule.class);

    private final AuditExportService exportService;
    private final SpringDataAuditLogRepository repository;
    private final Clock clock;
    private final Duration retention;

    AuditExportSchedule(AuditExportService exportService, SpringDataAuditLogRepository repository, Clock clock,
                        @Value("${orchestrate.audit.retention}") Duration retention) {
        this.exportService = exportService;
        this.repository = repository;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${orchestrate.audit.export.cron}")
    @SchedulerLock(name = "AuditLogExport", lockAtLeastFor = "PT1M", lockAtMostFor = "PT1H")
    public void exportExpiredRecords() {
        Instant before = clock.instant().minus(retention).truncatedTo(ChronoUnit.DAYS);
        if (!repository.existsByOccurredAtBefore(before)) {
            return;
        }
        try {
            exportService.exportAndPurge(before);
        } catch (BusinessRuleViolationException ex) {
            log.warn("Scheduled audit export skipped: {}", ex.getMessage());
        }
    }
}
