package genius.project.orchestrate.audit.internal;

import genius.project.orchestrate.audit.AuditLogService;
import genius.project.orchestrate.audit.AuditRecord;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
class JpaAuditLogService implements AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(JpaAuditLogService.class);
    private static final String TRUNCATION_MARK = "…";

    static final String FAILURES_METRIC = "orchestrate.audit.write.failures";

    private final AuditLogWriter writer;
    private final MeterRegistry meterRegistry;

    JpaAuditLogService(AuditLogWriter writer, MeterRegistry meterRegistry) {
        this.writer = writer;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void record(AuditRecord entry) {
        try {
            writer.save(toEntity(entry));
        } catch (RuntimeException ex) {
            meterRegistry.counter(FAILURES_METRIC).increment();
            log.error("Could not store audit record: action={}, method={}",
                    entry.action(), entry.methodName(), ex);
        }
    }

    private static AuditLogEntity toEntity(AuditRecord entry) {
        return new AuditLogEntity(
                UUID.randomUUID(),
                entry.occurredAt(),
                entry.userId(),
                entry.action(),
                entry.methodName(),
                truncate(entry.arguments(), AuditLogEntity.ARGUMENTS_LENGTH),
                truncate(entry.result(), AuditLogEntity.RESULT_LENGTH),
                entry.success(),
                entry.errorType(),
                truncate(entry.errorMessage(), AuditLogEntity.ERROR_MESSAGE_LENGTH),
                Math.max(0, entry.durationMs()));
    }

    static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength - TRUNCATION_MARK.length()) + TRUNCATION_MARK;
    }
}
