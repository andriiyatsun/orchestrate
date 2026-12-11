package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.notification.NotificationInbox;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class NotificationWebConfiguration implements WebMvcConfigurer {

    private final ObjectProvider<NotificationInbox> inbox;

    NotificationWebConfiguration(ObjectProvider<NotificationInbox> inbox) {
        this.inbox = inbox;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new NotificationBadgeInterceptor(inbox))
                .excludePathPatterns("/api/**", "/css/**", "/js/**", "/samples/**", "/actuator/**");
    }
}
