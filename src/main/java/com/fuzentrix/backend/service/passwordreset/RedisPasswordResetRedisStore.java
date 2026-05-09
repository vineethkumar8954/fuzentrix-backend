package com.fuzentrix.backend.service.passwordreset;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class RedisPasswordResetRedisStore implements PasswordResetRedisStore {

    private static final String OTP_KEY_PREFIX = "lms:password-reset:otp:";
    private static final String OTP_ATTEMPTS_KEY_PREFIX = "lms:password-reset:otp:attempts:";
    private static final String OTP_COOLDOWN_KEY_PREFIX = "lms:password-reset:otp:cooldown:";
    private static final String VERIFIED_RESET_KEY_PREFIX = "lms:password-reset:verify:";
    private static final String IP_RATE_LIMIT_KEY_PREFIX = "lms:password-reset:ratelimit:ip:";
    private static final String EMAIL_RATE_LIMIT_KEY_PREFIX = "lms:password-reset:ratelimit:email:";

    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public long incrementIpRateLimit(String ipAddress, Duration ttl) {
        return incrementCounter(IP_RATE_LIMIT_KEY_PREFIX + ipAddress, ttl);
    }

    @Override
    public long incrementEmailRateLimit(String normalizedEmail, Duration ttl) {
        return incrementCounter(EMAIL_RATE_LIMIT_KEY_PREFIX + normalizedEmail, ttl);
    }

    @Override
    public boolean tryAcquireOtpCooldown(String normalizedEmail, Duration ttl) {
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(OTP_COOLDOWN_KEY_PREFIX + normalizedEmail, "1", ttl);
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public long getOtpCooldownSeconds(String normalizedEmail) {
        Long ttl = stringRedisTemplate.getExpire(OTP_COOLDOWN_KEY_PREFIX + normalizedEmail, TimeUnit.SECONDS);
        if (ttl == null || ttl < 0) {
            return 0;
        }
        return ttl;
    }

    @Override
    public void saveOtpChallenge(String normalizedEmail, PasswordResetChallengeState challengeState, Duration ttl) {
        HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
        hashOps.putAll(OTP_KEY_PREFIX + normalizedEmail, Map.of(
                "email", challengeState.email(),
                "otpHash", challengeState.otpHash(),
                "createdAt", challengeState.createdAt().toString(),
                "expiresAt", challengeState.expiresAt().toString(),
                "lastSentAt", challengeState.lastSentAt().toString()
        ));
        stringRedisTemplate.expire(OTP_KEY_PREFIX + normalizedEmail, ttl);
    }

    @Override
    public Optional<PasswordResetChallengeState> findOtpChallenge(String normalizedEmail) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(OTP_KEY_PREFIX + normalizedEmail);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new PasswordResetChallengeState(
                value(entries, "email"),
                value(entries, "otpHash"),
                OffsetDateTime.parse(value(entries, "createdAt")),
                OffsetDateTime.parse(value(entries, "expiresAt")),
                OffsetDateTime.parse(value(entries, "lastSentAt"))
        ));
    }

    @Override
    public long getOtpAttempts(String normalizedEmail) {
        String attempts = stringRedisTemplate.opsForValue().get(OTP_ATTEMPTS_KEY_PREFIX + normalizedEmail);
        if (attempts == null || attempts.isBlank()) {
            return 0;
        }
        return Long.parseLong(attempts);
    }

    @Override
    public long incrementOtpAttempts(String normalizedEmail, Duration ttl) {
        String key = OTP_ATTEMPTS_KEY_PREFIX + normalizedEmail;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            stringRedisTemplate.expire(key, ttl);
        }
        return count == null ? 0 : count;
    }

    @Override
    public void clearOtpAttempts(String normalizedEmail) {
        stringRedisTemplate.delete(OTP_ATTEMPTS_KEY_PREFIX + normalizedEmail);
    }

    @Override
    public void clearOtpState(String normalizedEmail) {
        stringRedisTemplate.delete(OTP_KEY_PREFIX + normalizedEmail);
        stringRedisTemplate.delete(OTP_ATTEMPTS_KEY_PREFIX + normalizedEmail);
        stringRedisTemplate.delete(OTP_COOLDOWN_KEY_PREFIX + normalizedEmail);
    }

    @Override
    public void saveVerifiedReset(String resetToken, VerifiedPasswordResetState verifiedPasswordResetState, Duration ttl) {
        HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
        hashOps.putAll(VERIFIED_RESET_KEY_PREFIX + resetToken, Map.of(
                "email", verifiedPasswordResetState.email(),
                "verifiedAt", verifiedPasswordResetState.verifiedAt().toString()
        ));
        stringRedisTemplate.expire(VERIFIED_RESET_KEY_PREFIX + resetToken, ttl);
    }

    @Override
    public Optional<VerifiedPasswordResetState> findVerifiedReset(String resetToken) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(VERIFIED_RESET_KEY_PREFIX + resetToken);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new VerifiedPasswordResetState(
                value(entries, "email"),
                OffsetDateTime.parse(value(entries, "verifiedAt"))
        ));
    }

    @Override
    public void deleteVerifiedReset(String resetToken) {
        stringRedisTemplate.delete(VERIFIED_RESET_KEY_PREFIX + resetToken);
    }

    private long incrementCounter(String key, Duration ttl) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            stringRedisTemplate.expire(key, ttl);
        }
        return count == null ? 0 : count;
    }

    private String value(Map<Object, Object> entries, String key) {
        Object value = entries.get(key);
        return value == null ? null : value.toString();
    }
}
