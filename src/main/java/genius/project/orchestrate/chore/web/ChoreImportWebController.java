package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreImportService;
import genius.project.orchestrate.chore.dto.ChoreImportReport;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.user.UserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}/import")
class ChoreImportWebController {

    static final String IMPORT_VIEW = "chores/import";

    static final Map<String, String> IMPORT_ERRORS = Map.of(
            "EMPTY_FILE", "Файл порожній. Оберіть CSV-файл з обов’язками.",
            "INVALID_IMPORT_HEADER",
            "Перший рядок файлу має бути заголовком name,description,recurrenceDays,requiresConfirmation.");

    private final ChoreImportService choreImportService;
    private final HouseholdService householdService;

    ChoreImportWebController(ChoreImportService choreImportService, HouseholdService householdService) {
        this.choreImportService = choreImportService;
        this.householdService = householdService;
    }

    @GetMapping
    String showImport(@PathVariable UUID householdId,
                      @AuthenticationPrincipal UserPrincipal principal,
                      Model model) {
        model.addAttribute("householdId", householdId);
        model.addAttribute("canManageChores", householdService.hasPermission(
                householdId, principal.getId(), MembershipPermission.MANAGE_CHORES));
        return IMPORT_VIEW;
    }

    @PostMapping
    String importChores(@PathVariable UUID householdId,
                        @RequestParam("file") MultipartFile file,
                        RedirectAttributes redirectAttributes) throws IOException {
        try {
            ChoreImportReport report = choreImportService.importChores(householdId, file.getBytes());
            redirectAttributes.addFlashAttribute("report", report);
            redirectAttributes.addFlashAttribute("successMessage", successMessage(report));
        } catch (ValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", IMPORT_ERRORS.getOrDefault(ex.getErrorCode(),
                    WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.INVALID_INPUT)));
        }
        return "redirect:/households/" + householdId + "/import";
    }

    private static String successMessage(ChoreImportReport report) {
        return report.skipped() == 0
                ? "Імпорт завершено: додано обов’язків — " + report.imported() + "."
                : "Імпорт завершено: додано " + report.imported() + ", пропущено рядків — " + report.skipped() + ".";
    }
}
