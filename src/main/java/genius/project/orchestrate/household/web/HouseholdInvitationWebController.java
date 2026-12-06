package genius.project.orchestrate.household.web;

import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.InvitationCodeResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}/invitation-code")
class HouseholdInvitationWebController {

    private final HouseholdService householdService;

    HouseholdInvitationWebController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @PostMapping
    String createCode(@PathVariable UUID householdId, RedirectAttributes redirectAttributes) {
        InvitationCodeResponse code = householdService.createInvitationCode(householdId);
        redirectAttributes.addFlashAttribute("successMessage", "Створено новий код запрошення: " + code.code() + ".");
        return "redirect:/households/" + householdId + "/board";
    }

    @PostMapping("/revoke")
    String revokeCode(@PathVariable UUID householdId, RedirectAttributes redirectAttributes) {
        householdService.revokeInvitationCode(householdId);
        redirectAttributes.addFlashAttribute("successMessage", "Код запрошення відкликано.");
        return "redirect:/households/" + householdId + "/board";
    }
}
