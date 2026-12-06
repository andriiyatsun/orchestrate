package genius.project.orchestrate.identity.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Ліміти запитів з однієї IP-адреси за вікно {@code window} для точок входу, які найлегше перебирати.
 */
@ConfigurationProperties("orchestrate.rate-limit")
record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("1m") Duration window,
        @DefaultValue("10") int login,
        @DefaultValue("5") int registration,
        @DefaultValue("10") int join,
        @DefaultValue("10") int imageAnalysis,
        @DefaultValue("30") int actuator,
        @DefaultValue("10000") int maxTrackedClients
) {
}
