package genius.project.orchestrate.chore.internal.imports;

import genius.project.orchestrate.chore.dto.ChoreCreateRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

@Component
class ChoreRowProcessor implements ItemProcessor<ChoreRow, ImportedChore> {

    private final Validator validator;

    ChoreRowProcessor(Validator validator) {
        this.validator = validator;
    }

    @Override
    public ImportedChore process(ChoreRow row) {
        ChoreCreateRequest request = new ChoreCreateRequest(
                row.name().strip(),
                row.description().isBlank() ? null : row.description().strip(),
                number(row),
                flag(row),
                null);
        Set<ConstraintViolation<ChoreCreateRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new RejectedRowException(row.line(), violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        return new ImportedChore(row.line(), request);
    }

    private static Integer number(ChoreRow row) {
        String value = row.recurrenceDays().strip();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException _) {
            throw new RejectedRowException(row.line(), "recurrenceDays must be a number");
        }
    }

    private static Boolean flag(ChoreRow row) {
        return switch (row.requiresConfirmation().strip()) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw new RejectedRowException(row.line(), "requiresConfirmation must be true or false");
        };
    }
}
