package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.swap.SwapRequestStatus;
import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
class SwapRequestMetrics implements MeterBinder {

    static final String METRIC = "orchestrate.swap.requests";

    private final SwapRequestRepository repository;

    SwapRequestMetrics(SwapRequestRepository repository) {
        this.repository = repository;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        for (SwapRequestStatus status : SwapRequestStatus.values()) {
            Gauge.builder(METRIC, repository, requests -> requests.countAllByStatus(status))
                    .tag("status", status.name().toLowerCase(Locale.ROOT))
                    .register(registry);
        }
    }
}
