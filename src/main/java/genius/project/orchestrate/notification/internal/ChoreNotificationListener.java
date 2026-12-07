package genius.project.orchestrate.notification.internal;

import genius.project.orchestrate.chore.TurnSwapRequestedEvent;
import genius.project.starter.notification.NotificationPublisher;
import java.util.HashMap;
import java.util.Map;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class ChoreNotificationListener {

    static final String TURN_SWAP_REQUESTED = "chore.turn-swap-requested";

    private final NotificationPublisher notificationPublisher;

    ChoreNotificationListener(NotificationPublisher notificationPublisher) {
        this.notificationPublisher = notificationPublisher;
    }

    @ApplicationModuleListener
    void on(TurnSwapRequestedEvent event) {
        Map<String, Object> details = new HashMap<>();
        details.put("choreId", event.choreId());
        details.put("fromUserId", event.fromUserId());
        details.put("toUserId", event.toUserId());
        details.put("swapType", event.swapType());
        if (event.cycleNumber() != null) {
            details.put("cycleNumber", String.valueOf(event.cycleNumber()));
        }
        notificationPublisher.publish(
                TURN_SWAP_REQUESTED,
                "Turn swap accepted for chore " + event.choreId(),
                details);
    }
}
