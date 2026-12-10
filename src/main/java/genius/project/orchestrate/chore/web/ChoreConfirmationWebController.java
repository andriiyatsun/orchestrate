package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.ChoreResponse;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}")
class ChoreConfirmationWebController {

    static final String CONFIRMATIONS_VIEW = "chores/confirmations";

    private final ChoreLifecycleService choreLifecycleService;
    private final ChoreCompletionService choreCompletionService;
    private final HouseholdService householdService;

    ChoreConfirmationWebController(ChoreLifecycleService choreLifecycleService,
                                   ChoreCompletionService choreCompletionService,
                                   HouseholdService householdService) {
        this.choreLifecycleService = choreLifecycleService;
        this.choreCompletionService = choreCompletionService;
        this.householdService = householdService;
    }

    @GetMapping("/confirmations")
    String showPending(@PathVariable UUID householdId,
                       @AuthenticationPrincipal UserPrincipal principal,
                       Model model) {
        UUID userId = principal.getId();
        boolean canConfirm = householdService.hasPermission(
                householdId, userId, MembershipPermission.CONFIRM_COMPLETIONS);
        List<PendingCompletionRow> rows = choreLifecycleService.listChores(householdId).stream()
                .filter(ChoreResponse::hasPendingCompletion)
                .flatMap(chore -> choreCompletionService.listCompletions(householdId, chore.id()).stream()
                        .filter(completion -> completion.status() == ConfirmationStatus.PENDING)
                        .map(completion -> PendingCompletionRow.of(chore, completion, userId, canConfirm)))
                .toList();
        model.addAttribute("householdId", householdId);
        model.addAttribute("canConfirm", canConfirm);
        model.addAttribute("rows", rows);
        return CONFIRMATIONS_VIEW;
    }

    @PostMapping("/chores/{choreId}/completions/{completionId}/confirmation")
    String decide(@PathVariable UUID householdId,
                  @PathVariable UUID choreId,
                  @PathVariable UUID completionId,
                  @RequestParam boolean approved,
                  @RequestParam(required = false) String comment,
                  RedirectAttributes redirectAttributes) {
        try {
            choreCompletionService.decideConfirmation(householdId, choreId, completionId, approved, comment);
        } catch (ValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.INVALID_INPUT));
            return "redirect:/households/" + householdId + "/confirmations";
        }
        redirectAttributes.addFlashAttribute("successMessage",
                approved ? "Виконання підтверджено." : "Виконання відхилено. Виконавець отримав сповіщення.");
        return "redirect:/households/" + householdId + "/confirmations";
    }
}
