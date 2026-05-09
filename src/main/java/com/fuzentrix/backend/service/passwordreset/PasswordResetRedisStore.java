package com.fuzentrix.backend.service.passwordreset;

import java.time.Duration;
import java.util.Optional;

public interface PasswordResetRedisStore {

    long incrementIpRateLimit(String ipAddress, Duration ttl);

    long incrementEmailRateLimit(String normalizedEmail, Duration ttl);

    boolean tryAcquireOtpCooldown(String normalizedEmail, Duration ttl);

    long getOtpCooldownSeconds(String normalizedEmail);

    void saveOtpChallenge(String normalizedEmail, PasswordResetChallengeState challengeState, Duration ttl);

    Optional<PasswordResetChallengeState> findOtpChallenge(String normalizedEmail);

    long getOtpAttempts(String normalizedEmail);

    long incrementOtpAttempts(String normalizedEmail, Duration ttl);

    void clearOtpAttempts(String normalizedEmail);

    void clearOtpState(String normalizedEmail);

    void saveVerifiedReset(String resetToken, VerifiedPasswordResetState verifiedPasswordResetState, Duration ttl);

    Optional<VerifiedPasswordResetState> findVerifiedReset(String resetToken);

    void deleteVerifiedReset(String resetToken);
}
