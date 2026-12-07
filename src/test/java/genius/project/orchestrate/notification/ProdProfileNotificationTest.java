package genius.project.orchestrate.notification;

import genius.project.orchestrate.TestcontainersConfiguration;
import genius.project.starter.notification.LoggingNotificationSender;
import genius.project.starter.notification.NotificationProperties;
import genius.project.starter.notification.NotificationSender;
import genius.project.starter.notification.WebhookNotificationSender;
import java.net.URI;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Перевіряє, що профіль {@code prod} вмикає webhook-канал сповіщень і перевизначає базові
 * налаштування. База даних — PostgreSQL 17 із Testcontainers; з'єднання підставляє
 * {@code @ServiceConnection}, тому змінні {@code ORCHESTRATE_DB_*} у тесті не задаються.
 */
@SpringBootTest(properties = {
        "ORCHESTRATE_NOTIFICATION_WEBHOOK_URL=https://hooks.example.test/orchestrate",
        "security.jwt.secret=test-secret-for-prod-profile-test-min-32-bytes-long"
})
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration.class)
class ProdProfileNotificationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private NotificationProperties properties;

    @Test
    @DisplayName("Профіль prod: сповіщення надсилаються на webhook з URL зі змінної оточення")
    void prodProfile_UsesWebhookChannel() {
        assertThat(context.getBean(NotificationSender.class)).isInstanceOf(WebhookNotificationSender.class);
        assertThat(context.getBeansOfType(LoggingNotificationSender.class)).isEmpty();
        assertThat(properties.getWebhook().getUrl()).isEqualTo(URI.create("https://hooks.example.test/orchestrate"));
        assertThat(properties.getSource()).isEqualTo("orchestrate-prod");
        assertThat(properties.isIncludeDetails()).isFalse();
    }

    @Test
    @DisplayName("Профіль prod: демонстраційні задачі планувальника вимкнені")
    void prodProfile_DisablesDemoJobs() {
        assertThat(context.containsBean("instanceDiagnosticsJob")).isFalse();
        assertThat(context.containsBean("activeInvitationCodesLogJob")).isFalse();
        assertThat(context.containsBean("pendingSwapRequestsLogJob")).isFalse();
    }

    @Test
    @DisplayName("Профіль prod перевизначає базові налаштування з application.properties")
    void prodProfile_OverridesBaseProperties() {
        assertThat(context.getEnvironment().getProperty("spring.jpa.show-sql")).isEqualTo("false");
        assertThat(context.getEnvironment().getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(context.getEnvironment().getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
    }
}
