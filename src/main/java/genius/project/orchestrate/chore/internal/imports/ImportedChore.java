package genius.project.orchestrate.chore.internal.imports;

import genius.project.orchestrate.chore.dto.ChoreCreateRequest;

record ImportedChore(int line, ChoreCreateRequest request) {
}
