package genius.project.orchestrate.chore.rest;

import genius.project.orchestrate.chore.ChoreImportService;
import genius.project.orchestrate.chore.dto.ChoreImportReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Tag(name = "Обов'язки", description = "Побутові обов'язки домогосподарства: створення, перегляд, зміна, видалення")
@RestController
@RequestMapping("/api/v1/households/{householdId}/chores/imports")
public class ChoreImportController {

    private final ChoreImportService choreImportService;

    public ChoreImportController(ChoreImportService choreImportService) {
        this.choreImportService = choreImportService;
    }

    @Operation(summary = "Імпортувати обов'язки з CSV",
            description = "Файл у UTF-8 із заголовком name,description,recurrenceDays,requiresConfirmation. "
                    + "Рядки з помилками пропускаються (не більше 100) і потрапляють у звіт.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Імпорт виконано, у відповіді звіт"),
            @ApiResponse(responseCode = "400", description = "Порожній файл або неправильний заголовок "
                    + "(EMPTY_FILE, INVALID_IMPORT_HEADER)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "403", description = "Бракує права MANAGE_CHORES (ACCESS_DENIED)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "413", description = "Файл більший за дозволений розмір (PAYLOAD_TOO_LARGE)",
                    content = @Content(mediaType = "application/problem+json"))
    })
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ChoreImportReport importChores(
            @Parameter(description = "Ідентифікатор домогосподарства", example = "9b2f6c3e-1a4d-4e5b-8f7a-0c1d2e3f4a5b")
            @PathVariable UUID householdId,
            @Schema(description = "CSV-файл з обов'язками") @RequestParam("file") MultipartFile file)
            throws IOException {
        return choreImportService.importChores(householdId, file.getBytes());
    }
}
