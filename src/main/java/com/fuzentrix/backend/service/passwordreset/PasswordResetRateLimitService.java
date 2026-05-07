package com.fuzentrix.backend.service.passwordreset;

import com.fuzentrix.backend.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class PasswordResetRateLimitService {

    private final PasswordResetRedisStore passwordResetRedisStore;

    @Value("${app.password-reset.rate-limit.ip-max-per-window:5}")
    private int ipMaxPerWindow;

    @Value("${app.password-reset.rate-limit.ip-window-seconds:900}")
    private long ipWindowSeconds;

    @Value("${app.password-reset.rate-limit.email-max-per-window:3}")
    private int emailMaxPerWindow;

    @Value("${app.password-reset.rate-limit.email-window-seconds:900}")
    private long emailWindowSeconds;

    public void enforceOtpRequestLimits(String ipAddress, String normalizedEmail) {
        long ipCount = passwordResetRedisStore.incrementIpRateLimit(ipAddress, Duration.ofSeconds(ipWindowSeconds));
        if (ipCount > ipMaxPerWindow) {
            throw new TooManyRequestsException("Too many password reset requests from this network. Please try again later.");
        }

        long emailCount = passwordResetRedisStore.incrementEmailRateLimit(
                normalizedEmail,
                Duration.ofSeconds(emailWindowSeconds)
        );
        if (emailCount > emailMaxPerWindow) {
            throw new TooManyRequestsException("Too many password reset requests for this email. Please wait before retrying.");
        }
    }
}
