package genius.project.orchestrate.common.web;

import genius.project.orchestrate.common.exception.Problems;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Неіснуючу сторінку браузер має побачити як HTML-шаблон {@code error/404}, а API лишається
 * на ProblemDetail. Загальний {@code GlobalExceptionHandler} інакше віддавав би JSON і для сторінок.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice
public class WebNotFoundAdvice {

    static final String API_PREFIX = "/api/";

    @ExceptionHandler(NoResourceFoundException.class)
    Object handleMissingResource(NoResourceFoundException ex, HttpServletRequest request) {
        if (request.getRequestURI().startsWith(API_PREFIX)) {
            return apiNotFound(ex, request);
        }
        ModelAndView view = new ModelAndView("error/404");
        view.setStatus(HttpStatus.NOT_FOUND);
        return view;
    }

    private static ResponseEntity<ProblemDetail> apiNotFound(NoResourceFoundException ex, HttpServletRequest request) {
        ProblemDetail body = Problems.create(HttpStatus.NOT_FOUND, "Resource not found",
                "No endpoint or resource matches the request.", "RESOURCE_NOT_FOUND",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }
}
