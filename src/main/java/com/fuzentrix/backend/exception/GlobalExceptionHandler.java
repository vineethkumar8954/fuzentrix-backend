package com.fuzentrix.backend.exception;

import java.util.HashMap;
import java.util.Map;

import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.fuzentrix.backend.dto.common.ApiResult;

import lombok.extern.slf4j.Slf4j;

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

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResult<Void>> handleAuthenticationFailed(AuthenticationException ex) {
        return ResponseEntity.status(401)
                .body(ApiResult.error(401, "Invalid email or password"));
    }

    // Catches AccessDeniedException thrown from SERVICE methods (not from @PreAuthorize).
    // @PreAuthorize failures are caught by the accessDeniedHandler in SecurityConfig.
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

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiResult<Void>> handleBadRequest(BadRequestException ex) {
        return ResponseEntity.status(400)
                .body(ApiResult.error(400, ex.getMessage()));
    }

    // IllegalArgumentException — may come from libraries with internal details; never forward message
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResult<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("IllegalArgumentException (not forwarded to client): {}", ex.getMessage());
        return ResponseEntity.status(400)
                .body(ApiResult.error(400, "Invalid request"));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResult<Void>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(409)
                .body(ApiResult.error(409, ex.getMessage()));
    }

    @ExceptionHandler(TaskRejectedException.class)
    public ResponseEntity<ApiResult<Void>> handleUploadQueueFull(TaskRejectedException ex) {
        log.warn("Upload executor queue full: {}", ex.getMessage());
        return ResponseEntity.status(503)
                .body(ApiResult.error(503, "Upload service is busy — try again later"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleGeneric(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.status(500)
                .body(ApiResult.error(500, "Internal server error"));
    }
}
