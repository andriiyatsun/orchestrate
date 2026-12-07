package genius.project.orchestrate.audit;

import java.time.Instant;

public interface AuditExportService {

    AuditExportReport exportAndPurge(Instant before);
}
