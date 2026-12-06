package genius.project.orchestrate.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.jspecify.annotations.NullMarked;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Єдиний обробник помилок REST API: перетворює винятки застосунку на {@code ProblemDetail}
 * (RFC 9457) зі стабільним полем {@code code}. Внутрішні деталі (SQL, версії, стек) у відповідь
 * не потрапляють.
 */
@NullMarked
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String PROBLEM_TYPE_BASE = "https://orchestrate.example.com/problems/";

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        ProblemDetail body = baseProblem(HttpStatus.NOT_FOUND, "Resource not found", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ProblemDetail> handleBusinessRule(BusinessRuleViolationException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.CONFLICT, "Business rule violation", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(InvalidStateTransitionException.class)
    public ResponseEntity<ProblemDetail> handleInvalidStateTransition(InvalidStateTransitionException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid state transition", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        List<Map<String, String>> errors = ex.getConstraintViolations().stream()
                .map(v -> Map.of(
                        "field", v.getPropertyPath().toString(),
                        "message", v.getMessage()))
                .toList();
        ProblemDetail body = baseProblem(HttpStatus.BAD_REQUEST, "Invalid request parameters",
                "One or more request parameters are invalid.", request);
        body.setProperty("code", "CONSTRAINT_VIOLATION");
        body.setProperty("errors", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ProblemDetail> handleUnknownSortProperty(PropertyReferenceException ex,
                                                                   HttpServletRequest request) {
        log.warn("Unknown sort property on {}: {}", request.getRequestURI(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.BAD_REQUEST, "Invalid request parameters",
                "Unknown sort property: " + ex.getPropertyName(), request);
        body.setProperty("code", "INVALID_SORT_PROPERTY");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();

        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Request body failed validation.");
        body.setTitle("Validation failed");
        body.setType(URI.create(PROBLEM_TYPE_BASE + "validation-failed"));
        body.setProperty("timestamp", Instant.now());
        body.setProperty("code", "VALIDATION_FAILED");
        body.setProperty("errors", errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Request body is malformed or contains fields that are not allowed for this resource.");
        body.setTitle("Malformed request body");
        body.setType(URI.create(PROBLEM_TYPE_BASE + "malformed-request-body"));
        body.setProperty("timestamp", Instant.now());
        body.setProperty("code", "MALFORMED_REQUEST_BODY");

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}",
                request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        ProblemDetail body = baseProblem(HttpStatus.CONFLICT, "Data integrity violation",
                "The request violates a database constraint.", request);
        body.setProperty("code", "DATA_INTEGRITY_VIOLATION");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * Одночасна зміна того самого об'єкта: дані вже змінено іншим запитом, і поточна операція
     * відкотилась. Клієнт має перечитати стан і повторити дію. Внутрішні деталі (версії, SQL)
     * у відповідь не потрапляють.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.warn("Concurrent modification on {}: {}", request.getRequestURI(), ex.getClass().getSimpleName());
        ProblemDetail body = baseProblem(HttpStatus.CONFLICT, "Concurrent modification",
                "The data has already been changed by another request. Reload the resource and try again.",
                request);
        body.setProperty("code", "CONCURRENT_MODIFICATION");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        log.warn("Authentication failed on {}: {}", request.getRequestURI(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.UNAUTHORIZED, "Authentication failed",
                "Invalid username or password.", request);
        body.setProperty("code", "INVALID_CREDENTIALS");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        ProblemDetail body = baseProblem(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error",
                "An unexpected error occurred while processing the request.", request);
        body.setProperty("code", "INTERNAL_ERROR");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ProblemDetail> handleValidation(ValidationException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.BAD_REQUEST, "Validation failed", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ProblemDetail> handleForbidden(ForbiddenException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ProblemDetail> handleUnauthorized(UnauthorizedException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = baseProblem(HttpStatus.UNAUTHORIZED, "Authentication failed", ex.getMessage(), request);
        body.setProperty("code", ex.getErrorCode());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    private ProblemDetail baseProblem(HttpStatus status, String title, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create(PROBLEM_TYPE_BASE + slug(title)));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    private String slug(String title) {
        return title.toLowerCase().replace(" ", "-");
    }

    private Map<String, String> toFieldError(FieldError error) {
        return Map.of(
                "field", error.getField(),
                "message", error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage());
    }
}