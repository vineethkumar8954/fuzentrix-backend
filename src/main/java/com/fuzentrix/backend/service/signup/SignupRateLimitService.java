package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class SignupRateLimitService {

    private final SignupRedisStore signupRedisStore;

    @Value("${app.otp.rate-limit.ip-max-per-window:20}")
    private int ipMaxPerWindow;

    @Value("${app.otp.rate-limit.ip-window-seconds:3600}")
    private long ipWindowSeconds;

    @Value("${app.otp.rate-limit.email-max-per-window:3}")
    private int emailMaxPerWindow;

    @Value("${app.otp.rate-limit.mobile-max-per-window:3}")
    private int mobileMaxPerWindow;

    @Value("${app.otp.rate-limit.contact-window-seconds:900}")
    private long contactWindowSeconds;

    public void enforceOtpRequestLimits(String ipAddress, String normalizedEmail, String normalizedMobile) {
        long ipCount = signupRedisStore.incrementIpRateLimit(ipAddress, Duration.ofSeconds(ipWindowSeconds));
        if (ipCount > ipMaxPerWindow) {
            throw new TooManyRequestsException("Too many OTP requests from this network. Please try again later.");
        }

        long emailCount = signupRedisStore.incrementEmailRateLimit(
                normalizedEmail,
                Duration.ofSeconds(contactWindowSeconds)
        );
        if (emailCount > emailMaxPerWindow) {
            throw new TooManyRequestsException("Too many OTP requests for this email. Please wait before retrying.");
        }

        long mobileCount = signupRedisStore.incrementMobileRateLimit(
                normalizedMobile,
                Duration.ofSeconds(contactWindowSeconds)
        );
        if (mobileCount > mobileMaxPerWindow) {
            throw new TooManyRequestsException("Too many OTP requests for this mobile number. Please wait before retrying.");
        }
    }
}
