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
    public void record(AuditRecord record) {
        try {
            writer.save(toEntity(record));
        } catch (RuntimeException ex) {
            meterRegistry.counter(FAILURES_METRIC).increment();
            log.error("Could not store audit record: action={}, method={}",
                    record.action(), record.methodName(), ex);
        }
    }

    private static AuditLogEntity toEntity(AuditRecord record) {
        return new AuditLogEntity(
                UUID.randomUUID(),
                record.occurredAt(),
                record.userId(),
                record.action(),
                record.methodName(),
                truncate(record.arguments(), AuditLogEntity.ARGUMENTS_LENGTH),
                truncate(record.result(), AuditLogEntity.RESULT_LENGTH),
                record.success(),
                record.errorType(),
                truncate(record.errorMessage(), AuditLogEntity.ERROR_MESSAGE_LENGTH),
                Math.max(0, record.durationMs()));
    }

    static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength - TRUNCATION_MARK.length()) + TRUNCATION_MARK;
    }
}
