package genius.project.orchestrate.common.exception;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.modulith.NamedInterface;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Єдине джерело тіла помилки RFC 9457 для обробника винятків, фільтрів безпеки й порад веб-шару:
 * тип будується з однієї бази, поля {@code timestamp} і {@code code} присутні завжди.
 */
@NamedInterface
public final class Problems {

    public static final String TYPE_BASE = "https://orchestrate.example.com/problems/";

    private Problems() {
    }

    public static ProblemDetail create(HttpStatus status, String title, String detail, String code,
                                       @Nullable String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(typeOf(title));
        if (instance != null) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("code", code);
        return problem;
    }

    public static URI typeOf(String title) {
        return URI.create(TYPE_BASE + title.toLowerCase(Locale.ROOT).replace(' ', '-'));
    }

    public static Map<String, Object> toOrderedMap(ProblemDetail problem) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", problem.getType().toString());
        body.put("title", problem.getTitle());
        body.put("status", problem.getStatus());
        body.put("detail", problem.getDetail());
        if (problem.getInstance() != null) {
            body.put("instance", problem.getInstance().toString());
        }
        if (problem.getProperties() != null) {
            problem.getProperties().forEach((name, value) ->
                    body.put(name, value instanceof Instant instant ? instant.toString() : value));
        }
        return body;
    }
}
