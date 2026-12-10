package genius.project.orchestrate.notification.web;

import genius.project.orchestrate.notification.NotificationInbox;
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

@Controller
@RequestMapping("/notifications")
class NotificationWebController {

    static final String LIST_VIEW = "notifications/list";
    static final int LIMIT = 50;

    private final NotificationInbox inbox;

    NotificationWebController(NotificationInbox inbox) {
        this.inbox = inbox;
    }

    @GetMapping
    String list(@AuthenticationPrincipal UserPrincipal principal, Model model) {
        model.addAttribute("notifications", inbox.recent(principal.getId(), LIMIT));
        return LIST_VIEW;
    }

    @GetMapping("/{notificationId}")
    String open(@PathVariable UUID notificationId, @AuthenticationPrincipal UserPrincipal principal) {
        return inbox.open(principal.getId(), notificationId)
                .filter(NotificationWebController::isLocalLink)
                .map(link -> "redirect:" + link)
                .orElse("redirect:/notifications");
    }

    @PostMapping("/read-all")
    String markAllRead(@AuthenticationPrincipal UserPrincipal principal, RedirectAttributes redirectAttributes) {
        inbox.markAllRead(principal.getId());
        redirectAttributes.addFlashAttribute("successMessage", "Усі сповіщення позначено прочитаними.");
        return "redirect:/notifications";
    }

    static boolean isLocalLink(String link) {
        return link.startsWith("/") && !link.startsWith("//");
    }
}
