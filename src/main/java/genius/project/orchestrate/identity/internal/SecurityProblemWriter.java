package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.common.exception.Problems;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Записує помилки безпеки у відповідь у форматі RFC 9457 (application/problem+json).
 * Тіло будує той самий {@code Problems}, що й у {@code GlobalExceptionHandler}: type, title, status, detail,
 * instance, timestamp і стабільне поле code. Потрібен тому, що помилки фільтрів безпеки виникають
 * до DispatcherServlet і не доходять до @RestControllerAdvice.
 */
@Component
class SecurityProblemWriter {

    private final JsonMapper jsonMapper;

    SecurityProblemWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    void write(HttpServletRequest request, HttpServletResponse response,
               HttpStatus status, String title, String detail, String code) throws IOException {
        ProblemDetail problem = Problems.create(status, title, detail, code, request.getRequestURI());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), Problems.toOrderedMap(problem));
    }
}
