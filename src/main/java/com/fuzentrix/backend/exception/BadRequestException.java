package com.fuzentrix.backend.exception;

/**
 * Thrown by service-layer code for business logic validation failures.
 * Only this exception type gets its message forwarded to clients.
 *
 * IMPORTANT: Never throw IllegalArgumentException for business validation.
 * IllegalArgumentException is also thrown by libraries (Hibernate, Jackson, etc.)
 * with internal details (class names, SQL fragments) that must not leak to clients.
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String userFacingMessage) {
        super(userFacingMessage);
    }
}
