package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.chore.ConfirmationStatus;
import genius.project.orchestrate.chore.dto.CompletionResponse;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/**
 * Дошка обов'язків для учасників: приєднання до групи виконання та позначка виконання.
 * Права перевіряються на сервері; приховані кнопки лише зручність інтерфейсу.
 */
@Controller
@RequestMapping("/households/{householdId}")
class ChoreBoardWebController {

    static final String BOARD_VIEW = "chores/board";

    private final ChoreLifecycleService choreLifecycleService;
    private final ChoreParticipantService choreParticipantService;
    private final ChoreCompletionService choreCompletionService;
    private final HouseholdService householdService;
    private final ChoreProposalService choreProposalService;

    ChoreBoardWebController(ChoreLifecycleService choreLifecycleService,
                            ChoreParticipantService choreParticipantService,
                            ChoreCompletionService choreCompletionService,
                            HouseholdService householdService,
                            ChoreProposalService choreProposalService) {
        this.choreLifecycleService = choreLifecycleService;
        this.choreParticipantService = choreParticipantService;
        this.choreCompletionService = choreCompletionService;
        this.householdService = householdService;
        this.choreProposalService = choreProposalService;
    }

    @GetMapping("/board")
    String showBoard(@PathVariable UUID householdId,
                     @AuthenticationPrincipal UserPrincipal principal,
                     Model model) {
        UUID userId = principal.getId();
        model.addAttribute("householdId", householdId);
        model.addAttribute("household", householdService.getHousehold(householdId));
        model.addAttribute("currentUserId", userId);
        boolean canManageChores = canManageChores(householdId, userId);
        model.addAttribute("canManageChores", canManageChores);
        model.addAttribute("proposals", canManageChores
                ? choreProposalService.listPending(householdId)
                : choreProposalService.listOwn(householdId));
        model.addAttribute("chores", choreLifecycleService.listChores(householdId));
        boolean canInvite = householdService.hasPermission(householdId, userId, MembershipPermission.INVITE_MEMBERS);
        model.addAttribute("canInvite", canInvite);
        if (canInvite) {
            model.addAttribute("invitationCode", householdService.activeInvitationCode(householdId).orElse(null));
        }
        return BOARD_VIEW;
    }

    @PostMapping("/chores/{choreId}/join")
    String joinChore(@PathVariable UUID householdId,
                     @PathVariable UUID choreId,
                     RedirectAttributes redirectAttributes) {
        choreParticipantService.joinChore(householdId, choreId);
        redirectAttributes.addFlashAttribute("successMessage", "Ви приєдналися до виконання обов’язку.");
        return boardRedirect(householdId);
    }

    @PostMapping("/chores/{choreId}/completions")
    String markCompleted(@PathVariable UUID householdId,
                         @PathVariable UUID choreId,
                         RedirectAttributes redirectAttributes) {
        CompletionResponse completion = choreCompletionService.markCompleted(householdId, choreId);
        redirectAttributes.addFlashAttribute("successMessage", completion.status() == ConfirmationStatus.PENDING
                ? "Виконання відмічено й очікує підтвердження."
                : "Виконання відмічено.");
        return boardRedirect(householdId);
    }

    private boolean canManageChores(UUID householdId, UUID userId) {
        return householdService.hasPermission(householdId, userId, MembershipPermission.MANAGE_CHORES);
    }

    private static String boardRedirect(UUID householdId) {
        return "redirect:/households/" + householdId + "/board";
    }
}
