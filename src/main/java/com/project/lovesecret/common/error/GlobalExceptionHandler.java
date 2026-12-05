package com.project.lovesecret.common.error;

import com.project.lovesecret.common.error.ConstraintErrorMapping.ConstraintError;
import com.project.lovesecret.common.web.RequestIdFilter;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * Turns every exception that reaches a controller into the SPEC §2 error body. SYSTEM errors keep
 * their generic message and 5xx bodies carry only a {@code traceId}: details go to the log, never to
 * the client ({@code .claude/rules/api-design.md}).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Constraint name (lower case, without table prefix) → business error, from every module. */
    private final Map<String, ConstraintError> constraintErrors;

    public GlobalExceptionHandler(ObjectProvider<ConstraintErrorMapping> mappings) {
        Map<String, ConstraintError> all = new HashMap<>();
        for (ConstraintErrorMapping mapping : mappings.orderedStream().toList()) {
            mapping.errors().forEach((name, error) -> {
                if (error.errorCode().category() != ErrorCode.Category.CLIENT) {
                    throw new IllegalStateException("Constraint " + name + " must map to a CLIENT error code");
                }
                if (all.put(name.toLowerCase(Locale.ROOT), error) != null) {
                    throw new IllegalStateException("Constraint " + name + " is mapped twice");
                }
            });
        }
        this.constraintErrors = Map.copyOf(all);
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiError> handleBusiness(BusinessException ex) {
        ErrorCode code = ex.errorCode();
        if (ex.field() != null) {
            return respond(code, ApiError.withFields(code, ex.getMessage(), Map.of(ex.field(), ex.getMessage())));
        }
        return respond(code, ApiError.of(code, ex.getMessage()));
    }

    /**
     * The database refused a write. A mapped constraint (e.g. {@code uk_users_email}) is a business
     * error the user can fix; an unmapped UNIQUE / foreign key violation is a race we did not foresee
     * ({@code CONFLICT}, "try again"); CHECK / NOT NULL violations are bugs (500). Never echo the
     * constraint name or SQL to the client.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> handleDataIntegrity(DataIntegrityViolationException ex) {
        String name = DatabaseConstraints.violatedConstraint(ex).orElse(null);
        ConstraintError mapped = name == null ? null : constraintErrors.get(name);
        if (mapped != null) {
            ErrorCode code = mapped.errorCode();
            ApiError body = mapped.field() == null
                    ? ApiError.of(code)
                    : ApiError.withFields(code, code.message(), Map.of(mapped.field(), code.message()));
            return respond(code, body);
        }
        ConstraintKind kind = DatabaseConstraints.kind(ex);
        if (kind == ConstraintKind.UNIQUE || kind == ConstraintKind.FOREIGN_KEY) {
            log.warn("Unmapped {} constraint violation: {}", kind, name);
            return respond(ErrorCode.CONFLICT, ApiError.of(ErrorCode.CONFLICT));
        }
        return internalError(ex);
    }

    /** {@code @Valid @RequestBody} failed: report every invalid field. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        addFieldErrors(fields, ex.getBindingResult().getFieldErrors());
        return validationError(fields);
    }

    /**
     * Spring's built-in method validation failed. This happens instead of
     * {@link MethodArgumentNotValidException} as soon as any controller parameter carries a
     * constraint, so a {@code @RequestBody}'s errors are reported per body field, not under the
     * parameter's name.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiError> handleMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            if (result instanceof ParameterErrors errors) {
                addFieldErrors(fields, errors.getFieldErrors());
            } else {
                String name = result.getMethodParameter().getParameterName();
                result.getResolvableErrors().forEach(error -> fields.putIfAbsent(name, error.getDefaultMessage()));
            }
        });
        return validationError(fields);
    }

    /**
     * A {@code @Validated} service method rejected its arguments. (Hibernate entity validation is
     * turned off in application.yml, so this never comes from a save.)
     */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            fields.putIfAbsent(lastNode(violation.getPropertyPath()), violation.getMessage());
        }
        return validationError(fields);
    }

    /**
     * The body could not be read. A value of the wrong type in a known field (an unknown enum constant, a date
     * that does not exist) is reported under that field, so the page can show it there; malformed JSON has no
     * field and gets the generic message.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex) {
        MismatchedInputException mismatch = causeOfType(ex, MismatchedInputException.class);
        String field = mismatch == null ? null : lastPropertyName(mismatch);
        if (field == null) {
            return respond(ErrorCode.VALIDATION_ERROR, ApiError.of(ErrorCode.VALIDATION_ERROR));
        }
        return validationError(Map.of(field, wrongTypeMessage(mismatch.getTargetType())));
    }

    /**
     * A path or query parameter of the wrong type. A query parameter is something the page chose (a tab, a
     * filter), so it is reported under its name with what it accepts, like a body field; a path variable is not an
     * input of the page and gets the generic message.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> handleUnreadableParameter(MethodArgumentTypeMismatchException ex) {
        if (ex.getParameter().hasParameterAnnotation(RequestParam.class)) {
            return validationError(Map.of(ex.getName(), wrongTypeMessage(ex.getRequiredType())));
        }
        return respond(ErrorCode.VALIDATION_ERROR, ApiError.of(ErrorCode.VALIDATION_ERROR));
    }

    /**
     * Security exceptions raised inside a controller (e.g. method security) must reach Spring
     * Security's filter, which answers 401 or 403 correctly. Rethrow instead of turning them into 500.
     */
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    void rethrowSecurity(RuntimeException ex) {
        throw ex;
    }

    /**
     * Everything else. Spring MVC's own exceptions (404 no handler, 405, 415, missing parameter,
     * {@code ResponseStatusException}…) implement {@link ErrorResponse} and keep their 4xx status;
     * only truly unexpected errors become 500, logged but never leaked to the client.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleOther(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse
                && errorResponse.getStatusCode().is4xxClientError()) {
            ErrorCode code =
                    ErrorCode.forClientStatus(errorResponse.getStatusCode().value());
            return ResponseEntity.status(errorResponse.getStatusCode()).body(ApiError.of(code));
        }
        return internalError(ex);
    }

    private static ResponseEntity<ApiError> internalError(Exception ex) {
        String traceId = RequestIdFilter.currentId();
        log.error("Unhandled exception (traceId={})", traceId, ex);
        return respond(ErrorCode.INTERNAL_ERROR, ApiError.withTraceId(ErrorCode.INTERNAL_ERROR, traceId));
    }

    /**
     * What the field expects, by its Java type. Only names from code (enum constants), never the value sent, so
     * the message cannot echo user input.
     */
    static String wrongTypeMessage(Class<?> targetType) {
        if (targetType != null && targetType.isEnum()) {
            String allowed = Arrays.stream(targetType.getEnumConstants())
                    .map(constant -> ((Enum<?>) constant).name())
                    .collect(Collectors.joining(", "));
            return "Giá trị này không được nhận. Chọn một trong: " + allowed + ".";
        }
        if (targetType == LocalDate.class) {
            return "Ngày phải có dạng năm-tháng-ngày (yyyy-MM-dd) và là ngày có thật, ví dụ 2026-02-14.";
        }
        if (isWholeNumber(targetType)) {
            return "Ô này cần một số nguyên, không có phần thập phân.";
        }
        if (targetType != null && (Number.class.isAssignableFrom(targetType) || isPrimitiveNumber(targetType))) {
            return "Ô này cần một số.";
        }
        if (targetType == Boolean.class || targetType == boolean.class) {
            return "Ô này chỉ nhận true hoặc false.";
        }
        return "Giá trị không đúng kiểu dữ liệu của ô này.";
    }

    private static boolean isWholeNumber(Class<?> type) {
        return type == Integer.class
                || type == int.class
                || type == Long.class
                || type == long.class
                || type == Short.class
                || type == short.class
                || type == Byte.class
                || type == byte.class;
    }

    private static boolean isPrimitiveNumber(Class<?> type) {
        return type.isPrimitive() && type != boolean.class && type != char.class && type != void.class;
    }

    /** Deepest named property of the JSON path, e.g. {@code countType}; {@code null} at the top level. */
    private static String lastPropertyName(MismatchedInputException ex) {
        String name = null;
        for (JacksonException.Reference reference : ex.getPath()) {
            if (reference.getPropertyName() != null) {
                name = reference.getPropertyName();
            }
        }
        return name;
    }

    private static <T extends Throwable> T causeOfType(Throwable ex, Class<T> type) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }
        return null;
    }

    private static void addFieldErrors(Map<String, String> fields, Iterable<FieldError> errors) {
        for (FieldError error : errors) {
            fields.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
    }

    /**
     * Name of the deepest named node, e.g. {@code "content"} for {@code create.arg0.content}.
     * Class-level constraints end in an unnamed node; JSON cannot have a null key, so those are
     * reported under {@value #WHOLE_OBJECT}.
     */
    static String lastNode(Path path) {
        String name = null;
        for (Path.Node node : path) {
            if (node.getName() != null) {
                name = node.getName();
            }
        }
        return name != null ? name : WHOLE_OBJECT;
    }

    static final String WHOLE_OBJECT = "_";

    private static ResponseEntity<ApiError> validationError(Map<String, String> fields) {
        ErrorCode code = ErrorCode.VALIDATION_ERROR;
        return respond(code, ApiError.withFields(code, code.message(), fields));
    }

    private static ResponseEntity<ApiError> respond(ErrorCode code, ApiError body) {
        return ResponseEntity.status(code.status()).body(body);
    }
}
