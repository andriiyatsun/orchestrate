package genius.project.orchestrate.common.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemsTest {

    @Test
    @DisplayName("тип будується з однієї бази, code і timestamp додаються завжди")
    void create_FillsAllFields() {
        ProblemDetail problem = Problems.create(HttpStatus.CONFLICT, "Business rule violation",
                "Already done.", "ALREADY_DONE", "/api/v1/households");

        assertThat(problem.getType()).hasToString(Problems.TYPE_BASE + "business-rule-violation");
        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getInstance()).hasToString("/api/v1/households");
        assertThat(problem.getProperties()).containsEntry("code", "ALREADY_DONE").containsKey("timestamp");
    }

    @Test
    @DisplayName("упорядкована мапа зберігає порядок полів RFC 9457 і перетворює час на рядок")
    void toOrderedMap_KeepsFieldOrder() {
        ProblemDetail problem = Problems.create(HttpStatus.UNAUTHORIZED, "Authentication failed",
                "Token expired.", "TOKEN_EXPIRED", "/api/v1/users");

        Map<String, Object> body = Problems.toOrderedMap(problem);

        assertThat(body.keySet()).containsExactly("type", "title", "status", "detail", "instance", "timestamp", "code");
        assertThat(body.get("timestamp")).isInstanceOf(String.class);
    }

    @Test
    @DisplayName("без адреси запиту поле instance пропускається")
    void create_WithoutInstance() {
        ProblemDetail problem = Problems.create(HttpStatus.BAD_REQUEST, "Validation failed",
                "Invalid.", "VALIDATION_FAILED", null);

        assertThat(problem.getInstance()).isNull();
        assertThat(Problems.toOrderedMap(problem)).doesNotContainKey("instance");
    }
}
