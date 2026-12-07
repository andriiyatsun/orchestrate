package genius.project.orchestrate.chore.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Звіт про імпорт обов'язків із CSV")
public record ChoreImportReport(
        @Schema(description = "Стан завдання", example = "COMPLETED")
        String status,
        @Schema(description = "Кількість прочитаних рядків", example = "5")
        long read,
        @Schema(description = "Кількість створених обов'язків", example = "4")
        long imported,
        @Schema(description = "Кількість пропущених рядків", example = "1")
        long skipped,
        @Schema(description = "Пропущені рядки з причинами")
        List<SkippedRow> skippedRows) {

    @Schema(description = "Пропущений рядок файлу")
    public record SkippedRow(
            @Schema(description = "Номер рядка у файлі", example = "3")
            int line,
            @Schema(description = "Причина", example = "name must not be blank")
            String reason) {
    }
}
