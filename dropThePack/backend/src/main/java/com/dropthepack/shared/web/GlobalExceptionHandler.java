package com.dropthepack.shared.web;

import com.dropthepack.shared.logging.RequestIds;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException e) {
        // the request line written by RequestLoggingFilter already carries the code; this adds the message
        log.debug("{}: {}", e.code(), e.getMessage());
        return body(e.code(), e.getMessage(), e.details());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> invalid(MethodArgumentNotValidException e) {
        Map<String, Object> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(f -> fields.putIfAbsent(f.getField(), f.getDefaultMessage()));
        return body(ErrorCode.VALIDATION_FAILED, "Some fields are invalid", fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> violations(ConstraintViolationException e) {
        Map<String, Object> fields = new LinkedHashMap<>();
        e.getConstraintViolations().forEach(v -> fields.put(v.getPropertyPath().toString(), v.getMessage()));
        return body(ErrorCode.VALIDATION_FAILED, "Some fields are invalid", fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingRequestHeaderException.class})
    ResponseEntity<ApiError> unreadable(Exception e) {
        return body(ErrorCode.BAD_REQUEST, "Malformed request: " + e.getMessage(), Map.of());
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    ResponseEntity<ApiError> optimistic(Exception e) {
        return body(ErrorCode.CONFLICT, "Someone else changed this at the same time. Refresh and try again.", Map.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> integrity(DataIntegrityViolationException e) {
        String msg = String.valueOf(e.getMostSpecificCause().getMessage());
        if (msg.contains("ux_segment_live_seq")) {
            return body(ErrorCode.LEG_TAKEN, "Another partner has just taken this leg", Map.of());
        }
        if (msg.contains("ux_segment_dp_once")) {
            return body(ErrorCode.ALREADY_IN_CHAIN, "You already carry a leg of this shipment", Map.of());
        }
        log.warn("Data integrity violation: {}", msg);
        return body(ErrorCode.CONFLICT, "The request conflicts with existing data", Map.of());
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    ResponseEntity<ApiError> denied(Exception e) {
        return body(ErrorCode.FORBIDDEN, "You are not allowed to do this", Map.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> noResource(NoResourceFoundException e) {
        return body(ErrorCode.NOT_FOUND, "Not found", Map.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unhandled error", e);
        return body(ErrorCode.INTERNAL, "Something went wrong on our side. Please try again.", Map.of());
    }

    /** Also records the code on the request, so the request's log line says which error was returned. */
    private static ResponseEntity<ApiError> body(ErrorCode code, String message, Map<String, Object> details) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            attrs.getRequest().setAttribute(RequestIds.ATTR_ERROR_CODE, code.name());
        }
        return ResponseEntity.status(code.status())
                .body(new ApiError(code.name(), message, details, RequestIds.current()));
    }
}
