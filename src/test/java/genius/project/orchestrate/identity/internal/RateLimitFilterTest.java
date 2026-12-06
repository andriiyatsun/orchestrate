package genius.project.orchestrate.identity.internal;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private static final RateLimitProperties PROPERTIES =
            new RateLimitProperties(true, Duration.ofMinutes(1), 3, 2, 3, 3, 5, 100);

    private MutableClock clock;
    private RateLimitFilter filter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-06T10:00:00Z"));
        filter = new RateLimitFilter(PROPERTIES, clock, new SecurityProblemWriter(JsonMapper.builder().build()));
    }

    @Test
    @DisplayName("вхід понад ліміт з однієї адреси: 429 RATE_LIMITED із Retry-After, ланцюг не викликається")
    void login_OverLimit_Returns429() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(perform("POST", "/api/v1/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse response = perform("POST", "/api/v1/auth/login", "10.0.0.1");

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.code")).isEqualTo("RATE_LIMITED");
    }

    @Test
    @DisplayName("ліміт рахується окремо для кожної адреси")
    void limit_IsPerClientAddress() throws Exception {
        for (int i = 0; i < 3; i++) {
            perform("POST", "/api/v1/auth/login", "10.0.0.1");
        }

        assertThat(perform("POST", "/api/v1/auth/login", "10.0.0.2").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("після завершення вікна запити знову проходять")
    void limit_ResetsAfterWindow() throws Exception {
        for (int i = 0; i < 4; i++) {
            perform("POST", "/api/v1/auth/login", "10.0.0.1");
        }

        clock.advance(Duration.ofSeconds(45));
        MockHttpServletResponse blocked = perform("POST", "/api/v1/auth/login", "10.0.0.1");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("15");

        clock.advance(Duration.ofSeconds(15));
        assertThat(perform("POST", "/api/v1/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("веб-вхід і REST-вхід мають спільний лічильник")
    void webAndRestLogin_ShareCounter() throws Exception {
        perform("POST", "/api/v1/auth/login", "10.0.0.1");
        perform("POST", "/login", "10.0.0.1");
        perform("POST", "/login", "10.0.0.1");

        assertThat(perform("POST", "/api/v1/auth/login", "10.0.0.1").getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("веб-реєстрація і REST-реєстрація мають спільний лічильник")
    void webAndRestRegistration_ShareCounter() throws Exception {
        perform("POST", "/register", "10.0.0.1");
        perform("POST", "/api/v1/users", "10.0.0.1");

        assertThat(perform("POST", "/register", "10.0.0.1").getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("реєстрація, приєднання, аналіз фото й Actuator обмежені своїми лімітами")
    void otherEntryPoints_AreLimited() throws Exception {
        assertBlockedAfter(2, "POST", "/api/v1/users");
        assertBlockedAfter(3, "POST", "/api/v1/households/join");
        assertBlockedAfter(3, "POST", "/api/v1/households/3fa85f64-5717-4562-b3fc-2c963f66afa6/image-analyses");
        assertBlockedAfter(3, "POST", "/households/3fa85f64-5717-4562-b3fc-2c963f66afa6/photos");
        assertBlockedAfter(5, "GET", "/actuator/health");
    }

    @Test
    @DisplayName("інші запити не обмежуються")
    void otherRequests_AreNotLimited() throws Exception {
        for (int i = 0; i < 20; i++) {
            assertThat(perform("GET", "/api/v1/users/me", "10.0.0.1").getStatus()).isEqualTo(200);
            assertThat(perform("GET", "/api/v1/households/3fa85f64-5717-4562-b3fc-2c963f66afa6/image-analyses",
                    "10.0.0.1").getStatus()).isEqualTo(200);
        }
    }

    private void assertBlockedAfter(int limit, String method, String uri) throws Exception {
        String address = "192.168.1." + uri.length();
        for (int i = 0; i < limit; i++) {
            assertThat(perform(method, uri, address).getStatus()).isEqualTo(200);
        }
        assertThat(perform(method, uri, address).getStatus()).isEqualTo(429);
    }

    private MockHttpServletResponse perform(String method, String uri, String address) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(address);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return response;
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
