package genius.project.orchestrate.chore.internal.imports;

import genius.project.orchestrate.chore.dto.ChoreImportReport.SkippedRow;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
class SkippedRowLog {

    private final Map<String, List<SkippedRow>> rows = new ConcurrentHashMap<>();

    void add(String importId, SkippedRow row) {
        rows.computeIfAbsent(importId, id -> new ArrayList<>()).add(row);
    }

    List<SkippedRow> take(String importId) {
        List<SkippedRow> taken = rows.remove(importId);
        return taken == null ? List.of() : List.copyOf(taken);
    }
}
