package genius.project.orchestrate.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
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
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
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

    private static final String ERRORS_FIELD = "errors";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final URI ABOUT_BLANK = URI.create("about:blank");

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        ProblemDetail body = Problems.create(HttpStatus.NOT_FOUND, "Resource not found",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ProblemDetail> handleBusinessRule(BusinessRuleViolationException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.CONFLICT, "Business rule violation",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleServiceUnavailable(ServiceUnavailableException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    @ExceptionHandler(InvalidStateTransitionException.class)
    public ResponseEntity<ProblemDetail> handleInvalidStateTransition(InvalidStateTransitionException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.CONFLICT, "Invalid state transition",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        List<Map<String, String>> errors = ex.getConstraintViolations().stream()
                .map(v -> fieldError(
                        v.getPropertyPath().toString(),
                        v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName(),
                        v.getMessage()))
                .toList();
        ProblemDetail body = Problems.create(HttpStatus.BAD_REQUEST, "Invalid request parameters",
                "One or more request parameters are invalid.",
                "CONSTRAINT_VIOLATION", request.getRequestURI());
        body.setProperty(ERRORS_FIELD, errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ProblemDetail> handleUnknownSortProperty(PropertyReferenceException ex,
                                                                   HttpServletRequest request) {
        log.warn("Unknown sort property on {}: {}", request.getRequestURI(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.BAD_REQUEST, "Invalid request parameters",
                "Unknown sort property: " + ex.getPropertyName(),
                "INVALID_SORT_PROPERTY", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();

        ProblemDetail body = Problems.create(HttpStatus.BAD_REQUEST, "Validation failed",
                "Request body failed validation.", "VALIDATION_FAILED", requestUri(request));
        body.setProperty(ERRORS_FIELD, errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = Problems.create(HttpStatus.BAD_REQUEST, "Malformed request body",
                "Request body is malformed or contains fields that are not allowed for this resource.",
                "MALFORMED_REQUEST_BODY", requestUri(request));
        Map<String, String> fieldError = bodyFieldError(ex);
        if (fieldError != null) {
            body.setDetail("Request body contains an invalid or unknown field.");
            body.setProperty(ERRORS_FIELD, List.of(fieldError));
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}",
                request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        ProblemDetail body = Problems.create(HttpStatus.CONFLICT, "Data integrity violation",
                "The request violates a database constraint.",
                "DATA_INTEGRITY_VIOLATION", request.getRequestURI());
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
        ProblemDetail body = Problems.create(HttpStatus.CONFLICT, "Concurrent modification",
                "The data has already been changed by another request. Reload the resource and try again.",
                "CONCURRENT_MODIFICATION", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        log.warn("Authentication failed on {}: {}", request.getRequestURI(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.UNAUTHORIZED, "Authentication failed",
                "Invalid username or password.", "INVALID_CREDENTIALS", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        ProblemDetail body = Problems.create(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error",
                "An unexpected error occurred while processing the request.",
                "INTERNAL_ERROR", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ProblemDetail> handleValidation(ValidationException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.BAD_REQUEST, "Validation failed",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ProblemDetail> handleForbidden(ForbiddenException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.FORBIDDEN, "Forbidden",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ProblemDetail> handleUnauthorized(UnauthorizedException ex, HttpServletRequest request) {
        log.warn("{}: {}", ex.getErrorCode(), ex.getMessage());
        ProblemDetail body = Problems.create(HttpStatus.UNAUTHORIZED, "Authentication failed",
                ex.getMessage(), ex.getErrorCode(), request.getRequestURI());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            completeProblem(problem, codeFor(ex, statusCode), request);
        }
        return response;
    }

    private static void completeProblem(ProblemDetail problem, String code, WebRequest request) {
        if (problem.getTitle() != null && (problem.getType() == null || ABOUT_BLANK.equals(problem.getType()))) {
            problem.setType(Problems.typeOf(problem.getTitle()));
        }
        if (problem.getInstance() == null) {
            String uri = requestUri(request);
            if (uri != null) {
                problem.setInstance(URI.create(uri));
            }
        }
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("code", code);
    }

    static String codeFor(Exception ex, HttpStatusCode status) {
        if (ex instanceof MissingServletRequestParameterException) {
            return "MISSING_PARAMETER";
        }
        if (ex instanceof MissingPathVariableException) {
            return "MISSING_PATH_VARIABLE";
        }
        if (ex instanceof TypeMismatchException) {
            return "INVALID_PARAMETER_VALUE";
        }
        return switch (status.value()) {
            case 400 -> "BAD_REQUEST";
            case 404 -> "RESOURCE_NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 406 -> "NOT_ACCEPTABLE";
            case 413 -> "PAYLOAD_TOO_LARGE";
            case 415 -> "UNSUPPORTED_MEDIA_TYPE";
            case 503 -> "SERVICE_UNAVAILABLE";
            default -> "REQUEST_REJECTED";
        };
    }

    private static @Nullable String requestUri(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getRequestURI()
                : null;
    }

    private Map<String, String> toFieldError(FieldError error) {
        return fieldError(
                error.getField(),
                error.getCode() == null ? "Invalid" : error.getCode(),
                error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage());
    }

    private static @Nullable Map<String, String> bodyFieldError(HttpMessageNotReadableException ex) {
        if (!(ex.getCause() instanceof DatabindException cause)) {
            return null;
        }
        String field = fieldPath(cause.getPath());
        if (field.isEmpty()) {
            return null;
        }
        return cause instanceof UnrecognizedPropertyException
                ? fieldError(field, "UNKNOWN_FIELD", "is not allowed for this resource")
                : fieldError(field, "INVALID_VALUE", "has an invalid value or type");
    }

    private static String fieldPath(List<JacksonException.Reference> path) {
        StringBuilder result = new StringBuilder();
        for (JacksonException.Reference reference : path) {
            if (reference.getPropertyName() != null) {
                if (!result.isEmpty()) {
                    result.append('.');
                }
                result.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                result.append('[').append(reference.getIndex()).append(']');
            }
        }
        return result.toString();
    }

    private static Map<String, String> fieldError(String field, String code, String message) {
        Map<String, String> result = new LinkedHashMap<>();
        result.put("field", field);
        result.put("code", code);
        result.put("message", message);
        return result;
    }
}