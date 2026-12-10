package genius.project.orchestrate.identity.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Обмежує частоту запитів з однієї IP-адреси до входу, реєстрації, приєднання до дому, аналізу фото
 * та Actuator. Лічильник рахує запити у фіксованому вікні; понад ліміт — 429 {@code RATE_LIMITED}
 * із заголовком {@code Retry-After}. IP-адресу за довіреним проксі Tomcat бере з {@code X-Forwarded-For}.
 */
class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "login";

    static final String RATE_LIMITED = "RATE_LIMITED";

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final List<Rule> rules;
    private final long windowMillis;
    private final int maxTrackedClients;
    private final Clock clock;
    private final SecurityProblemWriter problemWriter;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    RateLimitFilter(RateLimitProperties properties, Clock clock, SecurityProblemWriter problemWriter) {
        PathPatternParser parser = PathPatternParser.defaultInstance;
        this.rules = List.of(
                new Rule(LOGIN_PATH, HttpMethod.POST, parser.parse("/api/v1/auth/login"), properties.login()),
                new Rule(LOGIN_PATH, HttpMethod.POST, parser.parse("/api/v1/auth/refresh"), properties.login()),
                new Rule(LOGIN_PATH, HttpMethod.POST, parser.parse("/login"), properties.login()),
                new Rule("registration", HttpMethod.POST, parser.parse("/api/v1/users"), properties.registration()),
                new Rule("registration", HttpMethod.POST, parser.parse("/register"), properties.registration()),
                new Rule("join", HttpMethod.POST, parser.parse("/api/v1/households/join"), properties.join()),
                new Rule("image-analysis", HttpMethod.POST,
                        parser.parse("/api/v1/households/{householdId}/image-analyses"), properties.imageAnalysis()),
                new Rule("image-analysis", HttpMethod.POST,
                        parser.parse("/households/{householdId}/photos"), properties.imageAnalysis()),
                new Rule("actuator", null, parser.parse("/actuator/**"), properties.actuator()));
        this.windowMillis = properties.window().toMillis();
        this.maxTrackedClients = properties.maxTrackedClients();
        this.clock = clock;
        this.problemWriter = problemWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = matchingRule(request);
        if (rule == null) {
            chain.doFilter(request, response);
            return;
        }

        long now = clock.millis();
        String key = rule.name() + '|' + request.getRemoteAddr();
        evictExpiredIfFull(now);
        Window window = windows.compute(key, (k, current) ->
                current == null || current.isExpired(now, windowMillis) ? new Window(now, 1) : current.increment());

        if (window.count() > rule.limit()) {
            long retryAfterSeconds = Math.max(1, (window.startedAt() + windowMillis - now + 999) / 1000);
            log.warn("Rate limit exceeded: rule={}, {} {}", rule.name(), request.getMethod(), request.getRequestURI());
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            problemWriter.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "Too many requests",
                    "Too many requests. Try again in " + retryAfterSeconds + " seconds.", RATE_LIMITED);
            return;
        }
        chain.doFilter(request, response);
    }

    private Rule matchingRule(HttpServletRequest request) {
        PathContainer path = PathContainer.parsePath(
                request.getRequestURI().substring(request.getContextPath().length()));
        for (Rule rule : rules) {
            if ((rule.method() == null || rule.method().matches(request.getMethod())) && rule.pattern().matches(path)) {
                return rule;
            }
        }
        return null;
    }

    private void evictExpiredIfFull(long now) {
        if (windows.size() >= maxTrackedClients) {
            windows.values().removeIf(window -> window.isExpired(now, windowMillis));
        }
    }

    private record Rule(String name, HttpMethod method, PathPattern pattern, int limit) {
    }

    private record Window(long startedAt, int count) {

        boolean isExpired(long now, long windowMillis) {
            return now - startedAt >= windowMillis;
        }

        Window increment() {
            return new Window(startedAt, count + 1);
        }
    }
}
