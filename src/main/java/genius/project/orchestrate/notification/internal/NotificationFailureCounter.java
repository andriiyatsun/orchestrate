package genius.project.orchestrate.notification.internal;

import genius.project.starter.notification.Notification;
import genius.project.starter.notification.NotificationFailureListener;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
class NotificationFailureCounter implements NotificationFailureListener {

    static final String METRIC = "orchestrate.notification.failures";

    private final MeterRegistry meterRegistry;

    NotificationFailureCounter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void onFailure(Notification notification, Exception cause) {
        meterRegistry.counter(METRIC, "topic", notification.topic()).increment();
    }
}
