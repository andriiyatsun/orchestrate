package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.user.UserAccountSummary;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/profile")
class ProfileWebController {

    private static final String PROFILE_REDIRECT = "redirect:/profile";

    static final String PROFILE_VIEW = "profile";
    static final String EMAIL_TAKEN = "EMAIL_ALREADY_TAKEN";
    static final String INVALID_OLD_PASSWORD = "INVALID_OLD_PASSWORD";

    private final UserService userService;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    ProfileWebController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    String show(@AuthenticationPrincipal UserPrincipal principal, Model model) {
        UserAccountSummary user = userService.accountOf(principal.getId());
        model.addAttribute("user", user);
        model.addAttribute("profileForm", ProfileForm.of(user));
        model.addAttribute("passwordForm", PasswordChangeForm.empty());
        return PROFILE_VIEW;
    }

    @PostMapping
    String updateProfile(@AuthenticationPrincipal UserPrincipal principal,
                         @Valid @ModelAttribute("profileForm") ProfileForm form,
                         BindingResult bindingResult,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        if (!bindingResult.hasErrors()) {
            try {
                userService.updateUser(principal.getId(), form.displayName(), form.email());
                redirectAttributes.addFlashAttribute("successMessage", "Профіль збережено.");
                return PROFILE_REDIRECT;
            } catch (BusinessRuleViolationException ex) {
                if (!EMAIL_TAKEN.equals(ex.getErrorCode())) {
                    throw ex;
                }
                bindingResult.rejectValue("email", EMAIL_TAKEN, "Ця електронна пошта вже використовується");
            }
        }
        model.addAttribute("user", userService.accountOf(principal.getId()));
        model.addAttribute("passwordForm", PasswordChangeForm.empty());
        return PROFILE_VIEW;
    }

    @PostMapping("/password")
    String changePassword(@AuthenticationPrincipal UserPrincipal principal,
                          @Valid @ModelAttribute("passwordForm") PasswordChangeForm form,
                          BindingResult bindingResult,
                          Model model,
                          RedirectAttributes redirectAttributes) {
        if (!bindingResult.hasErrors()) {
            try {
                userService.changePassword(principal.getId(), form.oldPassword(), form.newPassword());
                redirectAttributes.addFlashAttribute("successMessage", "Пароль змінено.");
                return PROFILE_REDIRECT;
            } catch (BusinessRuleViolationException ex) {
                if (!INVALID_OLD_PASSWORD.equals(ex.getErrorCode())) {
                    throw ex;
                }
                bindingResult.rejectValue("oldPassword", INVALID_OLD_PASSWORD, "Поточний пароль введено неправильно");
            }
        }
        UserAccountSummary user = userService.accountOf(principal.getId());
        model.addAttribute("user", user);
        model.addAttribute("profileForm", ProfileForm.of(user));
        return PROFILE_VIEW;
    }

    @PostMapping("/delete")
    String delete(@AuthenticationPrincipal UserPrincipal principal,
                  @RequestParam(defaultValue = "false") boolean confirmed,
                  Authentication authentication,
                  HttpServletRequest request,
                  HttpServletResponse response,
                  RedirectAttributes redirectAttributes) {
        if (!confirmed) {
            redirectAttributes.addFlashAttribute("errorMessage", "Підтвердіть видалення акаунта.");
            return PROFILE_REDIRECT;
        }
        userService.deleteUser(principal.getId());
        logoutHandler.logout(request, response, authentication);
        return "redirect:/login?deleted";
    }
}
