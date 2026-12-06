package genius.project.orchestrate.identity.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.time.Clock;

/**
 * Реєструє {@link RateLimitFilter} перед ланцюгами Spring Security, щоб перебір відсікався до
 * перевірки пароля. Вимикається властивістю {@code orchestrate.rate-limit.enabled=false}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimitProperties.class)
@ConditionalOnProperty(name = "orchestrate.rate-limit.enabled", havingValue = "true", matchIfMissing = true)
class RateLimitConfiguration {

    static final int RATE_LIMIT_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 20;

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitProperties properties,
                                                                        Clock clock,
                                                                        SecurityProblemWriter problemWriter) {
        FilterRegistrationBean<RateLimitFilter> registration =
                new FilterRegistrationBean<>(new RateLimitFilter(properties, clock, problemWriter));
        registration.setOrder(RATE_LIMIT_FILTER_ORDER);
        return registration;
    }
}
