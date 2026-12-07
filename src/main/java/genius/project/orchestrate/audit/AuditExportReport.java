package genius.project.orchestrate.audit;

import java.time.Instant;

public record AuditExportReport(
        String status,
        Instant before,
        String fileName,
        long read,
        long exported,
        long deleted,
        long skipped) {
}
