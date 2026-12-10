package genius.project.orchestrate.identity.internal;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ActuatorSecurityConfiguration {

    @Bean
    @Order(0)
    // CSRF is disabled on purpose: this chain protects a stateless JWT API, where the browser
    // never sends cookies for these endpoints and a CSRF token has nothing to protect.
    @SuppressWarnings("java:S4502")
    SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http) {
        return http
                // Увесь /actuator/**, а не лише експоновані ендпоінти: інакше запит до неекспонованого
                // (env, beans, heapdump) потрапляє у вебланцюг і отримує редирект на /login замість 404.
                .securityMatchers(matchers -> matchers
                        .requestMatchers(EndpointRequest.toAnyEndpoint())
                        .requestMatchers("/actuator/**"))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(EndpointRequest.to("health", "info")).permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .build();
    }
}