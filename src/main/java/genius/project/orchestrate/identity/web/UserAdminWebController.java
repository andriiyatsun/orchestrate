package genius.project.orchestrate.identity.web;

import genius.project.orchestrate.user.UserRole;
import genius.project.orchestrate.user.UserSummaries;
import genius.project.orchestrate.user.client.UserClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

@Controller
@RequestMapping("/admin/users")
@PreAuthorize("hasRole('ADMIN')")
class UserAdminWebController {

    static final String LIST_VIEW = "admin/users";

    private final UserSummaries userSummaries;
    private final UserClient userClient;

    UserAdminWebController(UserSummaries userSummaries, UserClient userClient) {
        this.userSummaries = userSummaries;
        this.userClient = userClient;
    }

    @GetMapping
    String listUsers(Model model) {
        List<AdminUserRow> rows = userSummaries.listAll().stream()
                .map(user -> new AdminUserRow(
                        user.displayName(),
                        user.email(),
                        userClient.roleOf(user.id()).orElse(UserRole.USER)))
                .toList();
        model.addAttribute("users", rows);
        return LIST_VIEW;
    }
}