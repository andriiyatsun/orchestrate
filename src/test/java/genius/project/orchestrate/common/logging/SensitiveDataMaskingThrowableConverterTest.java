package genius.project.orchestrate.common.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SensitiveDataMaskingThrowableConverter")
class SensitiveDataMaskingThrowableConverterTest {

    private static final String JWT =
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U";

    private final SensitiveDataMaskingThrowableConverter converter = new SensitiveDataMaskingThrowableConverter();

    @BeforeEach
    void setUp() {
        converter.setContext(new LoggerContext());
        converter.start();
    }

    @Test
    @DisplayName("маскує email і JWT у повідомленні винятку та його причини, стек лишається")
    void masksExceptionAndCauseMessages() {
        IllegalStateException cause = new IllegalStateException("token " + JWT + " rejected");
        RuntimeException error = new RuntimeException("user anna@example.com failed", cause);

        String output = converter.convert(eventWith(error));

        assertThat(output)
                .contains("user ***EMAIL*** failed", "token ***JWT*** rejected", "java.lang.RuntimeException",
                        "SensitiveDataMaskingThrowableConverterTest")
                .doesNotContain("anna@example.com", JWT);
    }

    @Test
    @DisplayName("подія без винятку дає порожній рядок")
    void noThrowable_Empty() {
        LoggingEvent event = new LoggingEvent();
        event.setLevel(Level.ERROR);
        event.setMessage("plain");

        assertThat(converter.convert(event)).isEmpty();
    }

    private static LoggingEvent eventWith(Throwable error) {
        LoggingEvent event = new LoggingEvent();
        event.setLevel(Level.ERROR);
        event.setMessage("failure");
        event.setThrowableProxy(new ThrowableProxy(error));
        return event;
    }
}
