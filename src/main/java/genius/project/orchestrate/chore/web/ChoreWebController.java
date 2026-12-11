package genius.project.orchestrate.chore.web;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequirePermission;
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
@RequestMapping("/households/{householdId}/chores")
class ChoreWebController {

    private static final String HOUSEHOLD_ID_ATTR = "householdId";

    private static final String SUCCESS_MESSAGE = "successMessage";

    static final String CREATE_FORM_VIEW = "chores/create-form";
    static final String EDIT_FORM_VIEW = "chores/edit-form";

    private final ChoreLifecycleService choreLifecycleService;

    ChoreWebController(ChoreLifecycleService choreLifecycleService) {
        this.choreLifecycleService = choreLifecycleService;
    }

    @ModelAttribute("difficulties")
    ChoreDifficulty[] difficulties() {
        return ChoreDifficulty.values();
    }

    @GetMapping
    String showBoard(@PathVariable UUID householdId) {
        return redirectToBoard(householdId);
    }

    @GetMapping("/new")
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    public String showCreateForm(@PathVariable UUID householdId, Model model) {
        model.addAttribute(HOUSEHOLD_ID_ATTR, householdId);
        model.addAttribute("form", CreateChoreForm.empty());
        return CREATE_FORM_VIEW;
    }

    @PostMapping
    String createChore(@PathVariable UUID householdId,
                       @Valid @ModelAttribute("form") CreateChoreForm form,
                       BindingResult bindingResult,
                       Model model,
                       RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            model.addAttribute(HOUSEHOLD_ID_ATTR, householdId);
            return CREATE_FORM_VIEW;
        }

        choreLifecycleService.createChore(householdId, form.name(), form.description(),
                form.recurrenceDaysValue(), form.requiresConfirmation(), form.difficulty());

        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE,
                "Обов’язок «" + form.name() + "» створено.");
        return redirectToBoard(householdId);
    }

    @GetMapping("/{choreId}/edit")
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    public String showEditForm(@PathVariable UUID householdId, @PathVariable UUID choreId, Model model) {
        ChoreResponse chore = choreLifecycleService.getChore(householdId, choreId);
        model.addAttribute(HOUSEHOLD_ID_ATTR, householdId);
        model.addAttribute("choreId", choreId);
        model.addAttribute("form", new CreateChoreForm(chore.name(), chore.description(),
                String.valueOf(chore.recurrenceDays()), chore.requiresConfirmation(), chore.difficulty()));
        return EDIT_FORM_VIEW;
    }

    @PostMapping("/{choreId}/edit")
    String updateChore(@PathVariable UUID householdId,
                       @PathVariable UUID choreId,
                       @Valid @ModelAttribute("form") CreateChoreForm form,
                       BindingResult bindingResult,
                       Model model,
                       RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            model.addAttribute(HOUSEHOLD_ID_ATTR, householdId);
            model.addAttribute("choreId", choreId);
            return EDIT_FORM_VIEW;
        }
        choreLifecycleService.updateChore(householdId, choreId, form.name(), form.description(),
                form.recurrenceDaysValue(), form.requiresConfirmation(), form.difficulty());
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Зміни збережено.");
        return ChoreDetailWebController.detailRedirect(householdId, choreId);
    }

    @PostMapping("/{choreId}/delete")
    String deleteChore(@PathVariable UUID householdId,
                       @PathVariable UUID choreId,
                       RedirectAttributes redirectAttributes) {
        choreLifecycleService.deleteChore(householdId, choreId);
        redirectAttributes.addFlashAttribute(SUCCESS_MESSAGE, "Обов’язок видалено разом з історією виконань.");
        return redirectToBoard(householdId);
    }

    private static String redirectToBoard(UUID householdId) {
        return "redirect:/households/" + householdId + "/board";
    }
}