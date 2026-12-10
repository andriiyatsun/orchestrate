package genius.project.orchestrate.swap.web;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.InvalidStateTransitionException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.common.web.WebErrorMessages;
import genius.project.orchestrate.swap.SwapRequestService;
import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.dto.SwapRequestRequest;
import genius.project.orchestrate.swap.dto.SwapRequestResponse;
import genius.project.orchestrate.swap.dto.SwapRequestStatusRequest;
import genius.project.orchestrate.swap.dto.SwapRequestUpdateRequest;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserSummary;
import genius.project.orchestrate.user.client.UserClient;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Controller
@RequestMapping("/households/{householdId}/chores/{choreId}/swaps")
class SwapWebController {

    private static final String SUCCESS_MESSAGE = "successMessage";

    static final String SWAPS_VIEW = "swaps/list";
    static final String EDIT_VIEW = "swaps/edit-form";

    private final SwapRequestService swapRequestService;
    private final ChoreClient choreClient;
    private final UserClient userClient;

    SwapWebController(SwapRequestService swapRequestService, ChoreClient choreClient, UserClient userClient) {
        this.swapRequestService = swapRequestService;
        this.choreClient = choreClient;
        this.userClient = userClient;
    }

    @GetMapping
    String showSwaps(@PathVariable UUID householdId,
                     @PathVariable UUID choreId,
                     @AuthenticationPrincipal UserPrincipal principal,
                     Model model) {
        model.addAttribute("form", SwapRequestForm.empty());
        return swapsView(householdId, choreId, principal.getId(), model);
    }

    @PostMapping
    String createSwap(@PathVariable UUID householdId,
                      @PathVariable UUID choreId,
                      @Valid @ModelAttribute("form") SwapRequestForm form,
                      BindingResult bindingResult,
                      @AuthenticationPrincipal UserPrincipal principal,
                      Model model,
                      RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return swapsView(householdId, choreId, principal.getId(), model);
        }
        boolean created = attempt(bindingResult, () -> swapRequestService.createSwapRequest(householdId, choreId,
                new SwapRequestRequest(form.receiverUserId(), form.swapType(), cycleFor(form.swapType(), form.cycleNumber()))));
        if (!created) {
            return swapsView(householdId, choreId, principal.getId(), model);
        }
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Запит на обмін надіслано.");
        return swapsRedirect(householdId, choreId);
    }

    @PostMapping("/{requestId}/accept")
    String accept(@PathVariable UUID householdId, @PathVariable UUID choreId, @PathVariable UUID requestId,
                  RedirectAttributes redirectAttributes) {
        swapRequestService.respondToSwapRequest(householdId, choreId, requestId,
                new SwapRequestStatusRequest(SwapRequestStatus.ACCEPTED));
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Обмін прийнято, черга оновлена.");
        return swapsRedirect(householdId, choreId);
    }

    @PostMapping("/{requestId}/reject")
    String reject(@PathVariable UUID householdId, @PathVariable UUID choreId, @PathVariable UUID requestId,
                  RedirectAttributes redirectAttributes) {
        swapRequestService.respondToSwapRequest(householdId, choreId, requestId,
                new SwapRequestStatusRequest(SwapRequestStatus.REJECTED));
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Запит на обмін відхилено.");
        return swapsRedirect(householdId, choreId);
    }

    @PostMapping("/{requestId}/delete")
    String delete(@PathVariable UUID householdId, @PathVariable UUID choreId, @PathVariable UUID requestId,
                  RedirectAttributes redirectAttributes) {
        swapRequestService.deleteSwapRequest(householdId, choreId, requestId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Запит на обмін видалено.");
        return swapsRedirect(householdId, choreId);
    }

    @GetMapping("/{requestId}/edit")
    String showEditForm(@PathVariable UUID householdId, @PathVariable UUID choreId, @PathVariable UUID requestId,
                        Model model) {
        SwapRequestResponse request = swapRequestService.getSwapRequest(householdId, choreId, requestId);
        model.addAttribute("form", new SwapRequestEditForm(request.swapType(), request.cycleNumber()));
        return editView(householdId, choreId, request, model);
    }

    @PostMapping("/{requestId}/edit")
    String update(@PathVariable UUID householdId,
                  @PathVariable UUID choreId,
                  @PathVariable UUID requestId,
                  @Valid @ModelAttribute("form") SwapRequestEditForm form,
                  BindingResult bindingResult,
                  Model model,
                  RedirectAttributes redirectAttributes) {
        if (!bindingResult.hasErrors() && attempt(bindingResult, () -> swapRequestService.updateSwapRequest(
                householdId, choreId, requestId,
                new SwapRequestUpdateRequest(form.swapType(), cycleFor(form.swapType(), form.cycleNumber()))))) {
            redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Запит на обмін змінено.");
            return swapsRedirect(householdId, choreId);
        }
        return editView(householdId, choreId, swapRequestService.getSwapRequest(householdId, choreId, requestId), model);
    }

    private static boolean attempt(BindingResult bindingResult, Supplier<SwapRequestResponse> action) {
        try {
            action.get();
            return true;
        } catch (ValidationException ex) {
            bindingResult.reject(ex.getErrorCode(), WebErrorMessages.forCode(ex.getErrorCode(), ex.getErrorCode()));
        } catch (BusinessRuleViolationException ex) {
            bindingResult.reject(ex.getErrorCode(), WebErrorMessages.forCode(ex.getErrorCode(), ex.getErrorCode()));
        } catch (InvalidStateTransitionException ex) {
            bindingResult.reject(ex.getErrorCode(), WebErrorMessages.forCode(ex.getErrorCode(), ex.getErrorCode()));
        }
        return false;
    }

    private static Integer cycleFor(SwapType swapType, Integer cycleNumber) {
        return swapType == SwapType.PERMANENT ? null : cycleNumber;
    }

    private String swapsView(UUID householdId, UUID choreId, UUID userId, Model model) {
        List<SwapRequestResponse> requests = swapRequestService.getSwapRequests(householdId, choreId);
        List<UUID> partnerIds = choreClient.participantIdsOf(choreId).stream()
                .filter(participantId -> !participantId.equals(userId))
                .toList();
        Map<UUID, String> names = userClient.displayNamesOf(partnerIds);
        model.addAttribute("householdId", householdId);
        model.addAttribute("choreId", choreId);
        model.addAttribute("choreName", choreClient.nameOf(choreId));
        model.addAttribute("currentCycle", currentCycle(choreId));
        model.addAttribute("partners", partnerIds.stream()
                .map(partnerId -> new UserSummary(partnerId, names.get(partnerId)))
                .toList());
        model.addAttribute("incoming", requests.stream()
                .filter(request -> request.receiver().id().equals(userId))
                .toList());
        model.addAttribute("outgoing", requests.stream()
                .filter(request -> request.initiator().id().equals(userId))
                .toList());
        return SWAPS_VIEW;
    }

    private int currentCycle(UUID choreId) {
        try {
            return choreClient.currentCycleNumber(choreId);
        } catch (ResourceNotFoundException ex) {
            return 0;
        }
    }

    private String editView(UUID householdId, UUID choreId, SwapRequestResponse request, Model model) {
        model.addAttribute("householdId", householdId);
        model.addAttribute("choreId", choreId);
        model.addAttribute("request", request);
        return EDIT_VIEW;
    }

    private static String swapsRedirect(UUID householdId, UUID choreId) {
        return "redirect:/households/" + householdId + "/chores/" + choreId + "/swaps";
    }
}
