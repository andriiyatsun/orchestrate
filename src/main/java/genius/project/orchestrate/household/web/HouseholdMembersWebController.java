package genius.project.orchestrate.household.web;

import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.dto.HouseholdResponse;
import genius.project.orchestrate.user.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Controller
@RequestMapping("/households/{householdId}")
class HouseholdMembersWebController {

    private static final String SUCCESS_MESSAGE = "successMessage";

    static final String MEMBERS_VIEW = "households/members";
    static final String SETTINGS_VIEW = "households/settings";

    static final Map<MembershipPermission, String> PERMISSION_LABELS = labels();

    private final HouseholdService householdService;

    HouseholdMembersWebController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @GetMapping("/members")
    String showMembers(@PathVariable UUID householdId,
                       @AuthenticationPrincipal UserPrincipal principal,
                       Model model) {
        return membersView(householdService.getHousehold(householdId), principal.getId(), model);
    }

    @GetMapping("/settings")
    String showSettings(@PathVariable UUID householdId,
                        @AuthenticationPrincipal UserPrincipal principal,
                        Model model) {
        HouseholdResponse household = householdService.getHousehold(householdId);
        model.addAttribute("renameForm", new CreateHouseholdForm(household.name()));
        return settingsView(household, principal.getId(), model);
    }

    @PostMapping("/rename")
    String rename(@PathVariable UUID householdId,
                  @Valid @ModelAttribute("renameForm") CreateHouseholdForm form,
                  BindingResult bindingResult,
                  @AuthenticationPrincipal UserPrincipal principal,
                  Model model,
                  RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return settingsView(householdService.getHousehold(householdId), principal.getId(), model);
        }
        householdService.renameHousehold(householdId, form.name());
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Домогосподарство перейменовано.");
        return settingsRedirect(householdId);
    }

    @PostMapping("/members/{userId}/permissions")
    String updatePermissions(@PathVariable UUID householdId,
                             @PathVariable UUID userId,
                             @RequestParam(name = "permissions", required = false) List<MembershipPermission> permissions,
                             RedirectAttributes redirectAttributes) {
        Set<MembershipPermission> granted = permissions == null || permissions.isEmpty()
                ? EnumSet.noneOf(MembershipPermission.class)
                : EnumSet.copyOf(permissions);
        householdService.updatePermissions(householdId, userId, granted);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Права мешканця оновлено.");
        return membersRedirect(householdId);
    }

    @PostMapping("/members/{userId}/remove")
    String removeMember(@PathVariable UUID householdId,
                        @PathVariable UUID userId,
                        RedirectAttributes redirectAttributes) {
        householdService.removeMember(householdId, userId, false);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Мешканця вилучено з домогосподарства.");
        return membersRedirect(householdId);
    }

    @PostMapping("/leave")
    String leave(@PathVariable UUID householdId,
                 @AuthenticationPrincipal UserPrincipal principal,
                 RedirectAttributes redirectAttributes) {
        householdService.removeMember(householdId, principal.getId(), false);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Ви вийшли з домогосподарства.");
        return "redirect:/households";
    }

    @PostMapping("/ownership")
    String transferOwnership(@PathVariable UUID householdId,
                             @RequestParam UUID newOwnerUserId,
                             RedirectAttributes redirectAttributes) {
        householdService.transferOwnership(householdId, newOwnerUserId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Право власності передано.");
        return settingsRedirect(householdId);
    }

    @PostMapping("/delete")
    String delete(@PathVariable UUID householdId,
                  @RequestParam(defaultValue = "false") boolean confirmed,
                  RedirectAttributes redirectAttributes) {
        if (!confirmed) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Позначте, що розумієте наслідки: видалення знищує всю історію дому.");
            return settingsRedirect(householdId);
        }
        householdService.deleteHousehold(householdId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Домогосподарство видалено.");
        return "redirect:/households";
    }

    private String membersView(HouseholdResponse household, UUID userId, Model model) {
        UUID householdId = household.id();
        boolean owner = household.owner() != null && userId.equals(household.owner().id());
        model.addAttribute("household", household);
        model.addAttribute("householdId", householdId);
        model.addAttribute("currentUserId", userId);
        model.addAttribute("owner", owner);
        model.addAttribute("canManageMembers",
                householdService.hasPermission(householdId, userId, MembershipPermission.MANAGE_MEMBERS));
        model.addAttribute("members", householdService.listMembers(householdId));
        model.addAttribute("permissionLabels", PERMISSION_LABELS);
        return MEMBERS_VIEW;
    }

    private String settingsView(HouseholdResponse household, UUID userId, Model model) {
        model.addAttribute("household", household);
        model.addAttribute("householdId", household.id());
        model.addAttribute("currentUserId", userId);
        model.addAttribute("owner", household.owner() != null && userId.equals(household.owner().id()));
        model.addAttribute("members", householdService.listMembers(household.id()));
        return SETTINGS_VIEW;
    }

    private static String membersRedirect(UUID householdId) {
        return "redirect:/households/" + householdId + "/members";
    }

    private static String settingsRedirect(UUID householdId) {
        return "redirect:/households/" + householdId + "/settings";
    }

    private static Map<MembershipPermission, String> labels() {
        Map<MembershipPermission, String> labels = new LinkedHashMap<>();
        labels.put(MembershipPermission.MANAGE_CHORES, "Керувати обов’язками");
        labels.put(MembershipPermission.CONFIRM_COMPLETIONS, "Підтверджувати виконання");
        labels.put(MembershipPermission.ASSIGN_PARTICIPANTS, "Додавати до груп виконання");
        labels.put(MembershipPermission.INVITE_MEMBERS, "Запрошувати мешканців");
        labels.put(MembershipPermission.MANAGE_MEMBERS, "Керувати мешканцями");
        return Collections.unmodifiableMap(labels);
    }
}
