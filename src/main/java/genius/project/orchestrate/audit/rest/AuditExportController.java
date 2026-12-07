package genius.project.orchestrate.audit.rest;

import genius.project.orchestrate.audit.AuditExportReport;
import genius.project.orchestrate.audit.AuditExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@Tag(name = "Адміністрування", description = "Операції, доступні лише адміністратору застосунку")
@RestController
@RequestMapping("/api/v1/admin/audit-log/exports")
class AuditExportController {

    private final AuditExportService exportService;

    AuditExportController(AuditExportService exportService) {
        this.exportService = exportService;
    }

    @Operation(summary = "Експортувати й очистити журнал аудиту",
            description = "Пише записи, старші за межу before, у CSV-файл на сервері і видаляє саме експортовані.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Завдання виконано, у відповіді звіт"),
            @ApiResponse(responseCode = "403", description = "Потрібна роль ADMIN (ACCESS_DENIED)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "409", description = "Межу вже експортовано або завдання триває",
                    content = @Content(mediaType = "application/problem+json"))
    })
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    AuditExportReport export(
            @Parameter(description = "Межа: експортуються записи, старші за цей момент",
                    example = "2026-09-01T00:00:00Z")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before) {
        return exportService.exportAndPurge(before);
    }
}
