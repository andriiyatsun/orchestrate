package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.ParticipantResponse;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/households/{householdId}/chores/{choreId}")
class ChoreDetailWebController {

    private static final String SUCCESS_MESSAGE = "successMessage";

    static final String DETAIL_VIEW = "chores/detail";

    private final ChoreLifecycleService choreLifecycleService;
    private final ChoreParticipantService choreParticipantService;
    private final ChoreCompletionService choreCompletionService;
    private final RotationService rotationService;
    private final HouseholdService householdService;
    private final UserClient userClient;

    ChoreDetailWebController(ChoreLifecycleService choreLifecycleService,
                             ChoreParticipantService choreParticipantService,
                             ChoreCompletionService choreCompletionService,
                             RotationService rotationService,
                             HouseholdService householdService,
                             UserClient userClient) {
        this.choreLifecycleService = choreLifecycleService;
        this.choreParticipantService = choreParticipantService;
        this.choreCompletionService = choreCompletionService;
        this.rotationService = rotationService;
        this.householdService = householdService;
        this.userClient = userClient;
    }

    @GetMapping
    String showChore(@PathVariable UUID householdId,
                     @PathVariable UUID choreId,
                     @AuthenticationPrincipal UserPrincipal principal,
                     Model model) {
        UUID userId = principal.getId();
        List<ParticipantResponse> participants = choreParticipantService.listParticipants(householdId, choreId);
        Set<UUID> participantIds = participants.stream()
                .map(participant -> participant.user().id())
                .collect(Collectors.toSet());
        boolean canAssign = householdService.hasPermission(householdId, userId, MembershipPermission.ASSIGN_PARTICIPANTS);
        boolean canManageChores = householdService.hasPermission(householdId, userId, MembershipPermission.MANAGE_CHORES);

        model.addAttribute("householdId", householdId);
        model.addAttribute("currentUserId", userId);
        model.addAttribute("chore", choreLifecycleService.getChore(householdId, choreId));
        model.addAttribute("assignment", choreParticipantService.getCurrentAssignment(householdId, choreId)
                .orElseGet(() -> AssignmentResponse.unassigned(choreId)));
        model.addAttribute("participants", participants);
        model.addAttribute("joined", participantIds.contains(userId));
        model.addAttribute("canAssign", canAssign);
        model.addAttribute("canManageChores", canManageChores);
        model.addAttribute("candidates", canAssign ? candidates(householdId, participantIds) : List.of());
        model.addAttribute("rotation", rotationService.getScheduleInHousehold(householdId, choreId).orElse(null));
        model.addAttribute("completions", choreCompletionService.listCompletions(householdId, choreId).stream()
                .sorted(Comparator.comparing(CompletionResponse::completedAt).reversed())
                .toList());
        return DETAIL_VIEW;
    }

    @PostMapping("/participants/me")
    String join(@PathVariable UUID householdId, @PathVariable UUID choreId, RedirectAttributes redirectAttributes) {
        choreParticipantService.joinChore(householdId, choreId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Ви приєдналися до групи виконання.");
        return detailRedirect(householdId, choreId);
    }

    @PostMapping("/participants")
    String addParticipant(@PathVariable UUID householdId,
                          @PathVariable UUID choreId,
                          @RequestParam UUID userId,
                          RedirectAttributes redirectAttributes) {
        ParticipantResponse participant = choreParticipantService.addParticipant(householdId, choreId, userId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE,
                "До групи додано: " + nameOf(participant) + ".");
        return detailRedirect(householdId, choreId);
    }

    @PostMapping("/participants/{userId}/remove")
    String removeParticipant(@PathVariable UUID householdId,
                             @PathVariable UUID choreId,
                             @PathVariable UUID userId,
                             @AuthenticationPrincipal UserPrincipal principal,
                             RedirectAttributes redirectAttributes) {
        choreParticipantService.removeMember(householdId, choreId, userId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, principal.getId().equals(userId)
                ? "Ви вийшли з групи виконання."
                : "Учасника вилучено з групи виконання.");
        return detailRedirect(householdId, choreId);
    }

    @PostMapping("/completions/{completionId}/delete")
    String deleteCompletion(@PathVariable UUID householdId,
                            @PathVariable UUID choreId,
                            @PathVariable UUID completionId,
                            RedirectAttributes redirectAttributes) {
        choreCompletionService.deleteCompletion(householdId, choreId, completionId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Запис про виконання видалено.");
        return detailRedirect(householdId, choreId);
    }

    private List<UserSummary> candidates(UUID householdId, Set<UUID> participantIds) {
        List<UUID> memberIds = householdService.memberIdsOf(householdId).stream()
                .filter(memberId -> !participantIds.contains(memberId))
                .toList();
        Map<UUID, String> names = userClient.displayNamesOf(memberIds);
        return memberIds.stream()
                .map(memberId -> new UserSummary(memberId, names.get(memberId)))
                .toList();
    }

    private static String nameOf(ParticipantResponse participant) {
        String name = participant.user().displayName();
        return name == null ? "мешканця" : name;
    }

    static String detailRedirect(UUID householdId, UUID choreId) {
        return "redirect:/households/" + householdId + "/chores/" + choreId;
    }
}
