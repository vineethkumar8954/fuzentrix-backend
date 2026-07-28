package com.fuzentrix.backend.exception;

public class SessionIdleTimeoutException extends UnauthorizedException {

    public SessionIdleTimeoutException() {
        super("SESSION_IDLE_TIMEOUT");
    }
}
