package genius.project.starter.notification;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Канал {@code webhook}: надсилає сповіщення як JSON методом POST на зовнішній URL.
 * Типовий вибір для prod-середовища.
 */
public class WebhookNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(WebhookNotificationSender.class);

    private final RestClient restClient;
    private final URI url;
    private final NotificationFailureListener failureListener;

    public WebhookNotificationSender(RestClient restClient, URI url) {
        this(restClient, url, (notification, cause) -> {
        });
    }

    public WebhookNotificationSender(RestClient restClient, URI url, NotificationFailureListener failureListener) {
        this.restClient = restClient;
        this.url = url;
        this.failureListener = failureListener;
    }

    @Override
    public void send(Notification notification) {
        try {
            restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(notification)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("Webhook notification was not delivered: topic={}", notification.topic(), ex);
            failureListener.onFailure(notification, ex);
        }
    }
}
