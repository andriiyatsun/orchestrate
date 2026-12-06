package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.user.UserService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/register")
class RegistrationWebController {

    static final String REGISTER_VIEW = "register";
    static final String EMAIL_TAKEN = "EMAIL_ALREADY_TAKEN";

    private final UserService userService;

    RegistrationWebController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    String showForm(Model model) {
        model.addAttribute("form", RegistrationForm.empty());
        return REGISTER_VIEW;
    }

    @PostMapping
    String register(@Valid @ModelAttribute("form") RegistrationForm form, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return REGISTER_VIEW;
        }
        try {
            userService.createUser(form.displayName(), form.email(), form.password());
        } catch (BusinessRuleViolationException ex) {
            if (!EMAIL_TAKEN.equals(ex.getErrorCode())) {
                throw ex;
            }
            bindingResult.rejectValue("email", EMAIL_TAKEN, "Ця електронна пошта вже використовується");
            return REGISTER_VIEW;
        }
        return "redirect:/login?registered";
    }
}
