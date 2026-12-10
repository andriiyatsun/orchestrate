package genius.project.orchestrate.aianalysis.web;

import genius.project.orchestrate.aianalysis.SuggestionTransferService;
import genius.project.orchestrate.aianalysis.SuggestionTransferService.TransferResult;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}/photos/{analysisId}/chores")
class SuggestionTransferWebController {

    private final SuggestionTransferService suggestionTransferService;

    SuggestionTransferWebController(SuggestionTransferService suggestionTransferService) {
        this.suggestionTransferService = suggestionTransferService;
    }

    @PostMapping
    String transfer(@PathVariable UUID householdId,
                    @PathVariable UUID analysisId,
                    @RequestParam(name = "suggestion", required = false) List<Integer> suggestionIndexes,
                    RedirectAttributes redirectAttributes) {
        try {
            TransferResult result = suggestionTransferService.transfer(householdId, analysisId, suggestionIndexes);
            redirectAttributes.addFlashAttribute("successMessage", result.proposed()
                    ? "Надіслано адміністраторам пропозицій: " + result.transferred() + "."
                    : "Додано обов’язків на дошку: " + result.transferred() + ".");
            return "redirect:/households/" + householdId + "/board";
        } catch (ValidationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    WebErrorMessages.forCode(ex.getErrorCode(), WebErrorMessages.INVALID_INPUT));
            return "redirect:/households/" + householdId + "/photos/" + analysisId;
        }
    }
}
