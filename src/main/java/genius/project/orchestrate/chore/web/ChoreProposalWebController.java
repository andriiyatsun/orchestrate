package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}")
class ChoreProposalWebController {

    static final String PROPOSE_FORM_VIEW = "chores/propose-form";
    private static final String SUCCESS_MESSAGE = "successMessage";

    private final ChoreProposalService choreProposalService;

    ChoreProposalWebController(ChoreProposalService choreProposalService) {
        this.choreProposalService = choreProposalService;
    }

    @ModelAttribute("difficulties")
    ChoreDifficulty[] difficulties() {
        return ChoreDifficulty.values();
    }

    @GetMapping("/chores/propose")
    String showProposeForm(@PathVariable UUID householdId, Model model) {
        model.addAttribute("householdId", householdId);
        model.addAttribute("form", CreateChoreForm.empty());
        return PROPOSE_FORM_VIEW;
    }

    @PostMapping("/chore-proposals")
    String propose(@PathVariable UUID householdId,
                   @Valid @ModelAttribute("form") CreateChoreForm form,
                   BindingResult bindingResult,
                   Model model,
                   RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("householdId", householdId);
            return PROPOSE_FORM_VIEW;
        }
        choreProposalService.propose(householdId, form.name(), form.description(), form.recurrenceDaysValue(),
                form.requiresConfirmation(), form.difficulty());
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE,
                "Пропозицію «" + form.name() + "» надіслано адміністраторам дому.");
        return boardRedirect(householdId);
    }

    @PostMapping("/chore-proposals/{proposalId}/accept")
    String accept(@PathVariable UUID householdId,
                  @PathVariable UUID proposalId,
                  RedirectAttributes redirectAttributes) {
        ChoreResponse chore = choreProposalService.accept(householdId, proposalId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE,
                "Пропозицію прийнято: обов’язок «" + chore.name() + "» додано на дошку.");
        return boardRedirect(householdId);
    }

    @PostMapping("/chore-proposals/{proposalId}/reject")
    String reject(@PathVariable UUID householdId,
                  @PathVariable UUID proposalId,
                  RedirectAttributes redirectAttributes) {
        choreProposalService.reject(householdId, proposalId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Пропозицію відхилено.");
        return boardRedirect(householdId);
    }

    private static String boardRedirect(UUID householdId) {
        return "redirect:/households/" + householdId + "/board";
    }
}
