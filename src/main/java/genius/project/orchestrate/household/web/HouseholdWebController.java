package genius.project.orchestrate.household.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import genius.project.orchestrate.household.HouseholdOverviewContributor;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.dto.MembershipResponse;
import genius.project.orchestrate.household.dto.UserHouseholdResponse;
import genius.project.orchestrate.user.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Controller
@RequestMapping("/households")
class HouseholdWebController {

    static final String LIST_VIEW = "households/list";

    private static final Set<String> JOIN_FIELD_ERRORS = Set.of(
            "INVITATION_CODE_NOT_FOUND", "INVITATION_CODE_EXPIRED", "ALREADY_HOUSEHOLD_MEMBER", "HOUSEHOLD_LIMIT_REACHED");

    private final HouseholdService householdService;
    private final ObjectProvider<HouseholdOverviewContributor> overviewContributors;

    HouseholdWebController(HouseholdService householdService,
                           ObjectProvider<HouseholdOverviewContributor> overviewContributors) {
        this.householdService = householdService;
        this.overviewContributors = overviewContributors;
    }

    @GetMapping
    String listHouseholds(@AuthenticationPrincipal UserPrincipal principal, Model model) {
        model.addAttribute("joinForm", JoinHouseholdForm.empty());
        return listView(principal, model);
    }

    @PostMapping("/join")
    String join(@Valid @ModelAttribute("joinForm") JoinHouseholdForm form,
                BindingResult bindingResult,
                @AuthenticationPrincipal UserPrincipal principal,
                Model model,
                RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return listView(principal, model);
        }
        MembershipResponse membership;
        try {
            membership = householdService.joinByInvitationCode(form.code());
        } catch (BusinessRuleViolationException ex) {
            return rejectCode(ex.getErrorCode(), ex, bindingResult, principal, model);
        } catch (ResourceNotFoundException ex) {
            return rejectCode(ex.getErrorCode(), ex, bindingResult, principal, model);
        }
        redirectAttributes.addFlashAttribute("successMessage", "Ви приєдналися до домогосподарства.");
        return "redirect:/households/" + membership.householdId() + "/board";
    }

    private String rejectCode(String errorCode, RuntimeException ex, BindingResult bindingResult,
                              UserPrincipal principal, Model model) {
        if (!JOIN_FIELD_ERRORS.contains(errorCode)) {
            throw ex;
        }
        bindingResult.rejectValue("code", errorCode, WebErrorMessages.forCode(errorCode, errorCode));
        return listView(principal, model);
    }

    private String listView(UserPrincipal principal, Model model) {
        List<UserHouseholdResponse> households = householdService.listHouseholdsOfUser(principal.getId());
        model.addAttribute("households", households);
        List<UUID> householdIds = households.stream().map(UserHouseholdResponse::householdId).toList();
        overviewContributors.orderedStream()
                .forEach(contributor -> model.addAllAttributes(contributor.overviewAttributes(householdIds)));
        return LIST_VIEW;
    }
}
