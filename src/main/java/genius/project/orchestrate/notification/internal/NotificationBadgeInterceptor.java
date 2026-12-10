package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.notification.NotificationInbox;
import genius.project.orchestrate.user.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

class NotificationBadgeInterceptor implements HandlerInterceptor {

    static final String ATTRIBUTE = "unreadNotifications";

    private final ObjectProvider<NotificationInbox> inbox;

    NotificationBadgeInterceptor(ObjectProvider<NotificationInbox> inbox) {
        this.inbox = inbox;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           ModelAndView modelAndView) {
        if (modelAndView == null || isRedirect(modelAndView)) {
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return;
        }
        NotificationInbox available = inbox.getIfAvailable();
        if (available != null) {
            modelAndView.addObject(ATTRIBUTE, available.unreadCount(principal.getId()));
        }
    }

    private static boolean isRedirect(ModelAndView modelAndView) {
        String viewName = modelAndView.getViewName();
        return viewName != null && viewName.startsWith("redirect:");
    }
}
