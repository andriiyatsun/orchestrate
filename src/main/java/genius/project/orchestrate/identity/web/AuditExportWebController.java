package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.audit.AuditExportReport;
import genius.project.orchestrate.audit.AuditExportService;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ValidationException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

@Controller
@RequestMapping("/admin/audit")
@PreAuthorize("hasRole('ADMIN')")
class AuditExportWebController {

    private static final String BEFORE = "before";

    static final String AUDIT_VIEW = "admin/audit";
    static final ZoneId ZONE = ZoneId.of("Europe/Kyiv");
    static final int DEFAULT_RETENTION_DAYS = 90;

    static final Map<String, String> EXPORT_ERRORS = Map.of(
            "EXPORT_BOUNDARY_IN_FUTURE", "Межа експорту має бути в минулому.",
            "AUDIT_EXPORT_ALREADY_DONE", "Записи до цієї межі вже експортовано.",
            "AUDIT_EXPORT_RUNNING", "Експорт уже виконується. Спробуйте трохи пізніше.");

    private final AuditExportService auditExportService;
    private final Clock clock;

    AuditExportWebController(AuditExportService auditExportService, Clock clock) {
        this.auditExportService = auditExportService;
        this.clock = clock;
    }

    @GetMapping
    String showExport(Model model) {
        if (!model.containsAttribute(BEFORE)) {
            LocalDate today = LocalDate.now(clock.withZone(ZONE));
            model.addAttribute(BEFORE, today.minusDays(DEFAULT_RETENTION_DAYS).atStartOfDay());
        }
        return AUDIT_VIEW;
    }

    @PostMapping
    String export(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime before,
                  RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute(BEFORE, before);
        try {
            AuditExportReport report = auditExportService.exportAndPurge(before.atZone(ZONE).toInstant());
            redirectAttributes.addFlashAttribute("report", report);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Експортовано записів: " + report.exported() + ", видалено: " + report.deleted() + ".");
        } catch (ValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", message(ex.getErrorCode()));
        } catch (BusinessRuleViolationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", message(ex.getErrorCode()));
        }
        return "redirect:/admin/audit";
    }

    private static String message(String code) {
        return EXPORT_ERRORS.getOrDefault(code, "Експорт не виконано. Перевірте межу та спробуйте ще раз.");
    }
}
