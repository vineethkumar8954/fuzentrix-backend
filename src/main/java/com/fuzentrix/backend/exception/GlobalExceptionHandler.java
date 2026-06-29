package com.fuzentrix.backend.exception;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fuzentrix.backend.dto.common.ApiResult;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.concurrent.RejectedExecutionException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(404)
                .body(ApiResult.error(404, ex.getMessage()));
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNotFoundException(NotFoundException ex) {
        return ResponseEntity.status(404)
                .body(ApiResult.error(404, ex.getMessage()));
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ApiResult<Void>> handleFrameworkNotFound(Exception ex) {
        log.warn("No route/resource found: {}", ex.getMessage());
        return ResponseEntity.status(404)
                .body(ApiResult.error(404, "Resource not found"));
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiResult<Void>> handleConflictException(ConflictException ex) {
        return ResponseEntity.status(409)
                .body(ApiResult.error(409, ex.getMessage()));
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiResult<Void>> handleUnauthorizedException(UnauthorizedException ex) {
        return ResponseEntity.status(401)
                .body(ApiResult.error(401, ex.getMessage()));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiResult<Void>> handleForbiddenException(ForbiddenException ex) {
        return ResponseEntity.status(403)
                .body(ApiResult.error(403, ex.getMessage()));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResult<Void>> handleAuthenticationFailed(AuthenticationException ex) {
        return ResponseEntity.status(401)
                .body(ApiResult.error(401, "Invalid email or password"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResult<Void>> handleForbidden(AccessDeniedException ex) {
        return ResponseEntity.status(403)
                .body(ApiResult.error(403, "Access denied"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResult<Map<String, String>>> handleValidation(
            MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> errors.put(e.getField(), e.getDefaultMessage()));
        return ResponseEntity.status(400)
                .body(ApiResult.<Map<String, String>>builder()
                        .success(false).statusCode(400)
                        .message("Validation failed").data(errors).build());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResult<Map<String, String>>> handleConstraintViolation(
            ConstraintViolationException ex) {
        Map<String, String> errors = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(
                        v -> {
                            String path = v.getPropertyPath().toString();
                            int dot = path.lastIndexOf('.');
                            return dot >= 0 ? path.substring(dot + 1) : path;
                        },
                        v -> v.getMessage(),
                        (a, b) -> a));
        return ResponseEntity.status(400)
                .body(ApiResult.<Map<String, String>>builder()
                        .success(false).statusCode(400)
                        .message("Validation failed").data(errors).build());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiResult<Void>> handleBadRequest(BadRequestException ex) {
        return ResponseEntity.status(400)
                .body(ApiResult.error(400, ex.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResult<Void>> handleMalformedJson(HttpMessageNotReadableException ex) {
        String message = buildMalformedJsonMessage(ex);
        log.warn("Malformed JSON request body: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(400)
                .body(ApiResult.error(400, message));
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiResult<Void>> handleTooManyRequests(TooManyRequestsException ex) {
        return ResponseEntity.status(429)
                .body(ApiResult.error(429, ex.getMessage()));
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ApiResult<Void>> handleServiceUnavailable(ServiceUnavailableException ex) {
        return ResponseEntity.status(503)
                .body(ApiResult.error(503, ex.getMessage()));
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ApiResult<Void>> handleStorageUnavailable(StorageException ex) {
        log.error("Storage operation failed: {}", ex.getMessage(), ex);
        return ResponseEntity.status(503)
                .body(ApiResult.error(503, "Upload storage is temporarily unavailable"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResult<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("IllegalArgumentException (not forwarded to client): {}", ex.getMessage());
        return ResponseEntity.status(400)
                .body(ApiResult.error(400, "Invalid request"));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResult<Void>> handleConflict(IllegalStateException ex) {
        log.debug("IllegalStateException: {}", ex.getMessage());
        return ResponseEntity.status(409)
                .body(ApiResult.error(409, ex.getMessage()));
    }

    @ExceptionHandler(TaskRejectedException.class)
    public ResponseEntity<ApiResult<Void>> handleUploadQueueFull(TaskRejectedException ex) {
        log.warn("Upload executor queue full: {}", ex.getMessage());
        return ResponseEntity.status(503)
                .body(ApiResult.error(503, "Upload service is busy — try again later"));
    }

    @ExceptionHandler(RejectedExecutionException.class)
    public ResponseEntity<ApiResult<Void>> handleProcessingQueueFull(RejectedExecutionException ex) {
        log.warn("Video processing executor queue full: {}", ex.getMessage());
        return ResponseEntity.status(429)
                .body(ApiResult.error(429, "Processing queue is full — try again later"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleGeneric(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(500)
                .body(ApiResult.error(500, "Internal server error"));
    }

    private String buildMalformedJsonMessage(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof JsonProcessingException jsonProcessingException) {
            JsonLocation location = jsonProcessingException.getLocation();
            if (location != null) {
                return "Malformed JSON request body at line %d, column %d"
                        .formatted(location.getLineNr(), location.getColumnNr());
            }
        }
        return "Malformed JSON request body";
    }
}
