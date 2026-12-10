package genius.project.orchestrate.identity.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Окремий ланцюг для Swagger UI і специфікації OpenAPI лише в профілі {@code dev}: сторінки
 * відкриваються без входу і не підпадають під CSP веб-інтерфейсу. В інших профілях ці шляхи
 * обробляє веб-ланцюг (вимагає входу), а в {@code prod} springdoc вимкнений.
 */
@Configuration(proxyBeanMethods = false)
@Profile("dev")
class DevToolsSecurityConfiguration {

    static final String[] DEV_TOOL_ENDPOINTS = {
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs",
            "/v3/api-docs/**"
    };

    @Bean
    @Order(0)
    // CSRF is disabled on purpose: this chain protects a stateless JWT API, where the browser
    // never sends cookies for these endpoints and a CSRF token has nothing to protect.
    @SuppressWarnings("java:S4502")
    SecurityFilterChain devToolsFilterChain(HttpSecurity http) {
        return http
                .securityMatcher(DEV_TOOL_ENDPOINTS)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, DEV_TOOL_ENDPOINTS).permitAll()
                        .anyRequest().denyAll())
                .build();
    }
}
