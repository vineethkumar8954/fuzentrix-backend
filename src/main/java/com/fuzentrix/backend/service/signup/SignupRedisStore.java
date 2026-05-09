package com.fuzentrix.backend.service.signup;

import java.time.Duration;
import java.util.Optional;

public interface SignupRedisStore {

    long incrementIpRateLimit(String ipAddress, Duration ttl);

    long incrementEmailRateLimit(String normalizedEmail, Duration ttl);

    long incrementMobileRateLimit(String normalizedMobile, Duration ttl);

    boolean tryAcquireOtpCooldown(String normalizedEmail, Duration ttl);

    long getOtpCooldownSeconds(String normalizedEmail);

    void saveOtpChallenge(String normalizedEmail, OtpChallengeState challengeState, Duration ttl);

    Optional<OtpChallengeState> findOtpChallenge(String normalizedEmail);

    long getOtpAttempts(String normalizedEmail);

    long incrementOtpAttempts(String normalizedEmail, Duration ttl);

    void clearOtpAttempts(String normalizedEmail);

    void clearOtpState(String normalizedEmail);

    void saveVerifiedSignup(String verificationToken, VerifiedSignupState verifiedSignupState, Duration ttl);

    Optional<VerifiedSignupState> findVerifiedSignup(String verificationToken);

    void deleteVerifiedSignup(String verificationToken);
}
