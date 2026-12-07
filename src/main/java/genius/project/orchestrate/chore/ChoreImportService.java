package genius.project.orchestrate.chore;

import genius.project.orchestrate.chore.dto.ChoreImportReport;

import java.util.UUID;

public interface ChoreImportService {

    ChoreImportReport importChores(UUID householdId, byte[] content);
}
