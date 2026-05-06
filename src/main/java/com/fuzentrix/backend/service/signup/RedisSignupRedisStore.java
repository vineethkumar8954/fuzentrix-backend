package com.fuzentrix.backend.service.signup;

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
public class RedisSignupRedisStore implements SignupRedisStore {

    private static final String OTP_KEY_PREFIX = "lms:signup:otp:";
    private static final String OTP_ATTEMPTS_KEY_PREFIX = "lms:signup:otp:attempts:";
    private static final String OTP_COOLDOWN_KEY_PREFIX = "lms:signup:otp:cooldown:";
    private static final String VERIFIED_SIGNUP_KEY_PREFIX = "lms:signup:verify:";
    private static final String IP_RATE_LIMIT_KEY_PREFIX = "lms:signup:ratelimit:ip:";
    private static final String EMAIL_RATE_LIMIT_KEY_PREFIX = "lms:signup:ratelimit:email:";
    private static final String MOBILE_RATE_LIMIT_KEY_PREFIX = "lms:signup:ratelimit:mobile:";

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
    public long incrementMobileRateLimit(String normalizedMobile, Duration ttl) {
        return incrementCounter(MOBILE_RATE_LIMIT_KEY_PREFIX + normalizedMobile, ttl);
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
    public void saveOtpChallenge(String normalizedEmail, OtpChallengeState challengeState, Duration ttl) {
        HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
        hashOps.putAll(OTP_KEY_PREFIX + normalizedEmail, Map.of(
                "email", challengeState.email(),
                "mobileNumber", challengeState.mobileNumber(),
                "otpHash", challengeState.otpHash(),
                "createdAt", challengeState.createdAt().toString(),
                "expiresAt", challengeState.expiresAt().toString(),
                "lastSentAt", challengeState.lastSentAt().toString()
        ));
        stringRedisTemplate.expire(OTP_KEY_PREFIX + normalizedEmail, ttl);
    }

    @Override
    public Optional<OtpChallengeState> findOtpChallenge(String normalizedEmail) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(OTP_KEY_PREFIX + normalizedEmail);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new OtpChallengeState(
                value(entries, "email"),
                value(entries, "mobileNumber"),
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
    public void saveVerifiedSignup(String verificationToken, VerifiedSignupState verifiedSignupState, Duration ttl) {
        HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
        hashOps.putAll(VERIFIED_SIGNUP_KEY_PREFIX + verificationToken, Map.of(
                "email", verifiedSignupState.email(),
                "mobileNumber", verifiedSignupState.mobileNumber(),
                "verifiedAt", verifiedSignupState.verifiedAt().toString()
        ));
        stringRedisTemplate.expire(VERIFIED_SIGNUP_KEY_PREFIX + verificationToken, ttl);
    }

    @Override
    public Optional<VerifiedSignupState> findVerifiedSignup(String verificationToken) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(VERIFIED_SIGNUP_KEY_PREFIX + verificationToken);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(new VerifiedSignupState(
                value(entries, "email"),
                value(entries, "mobileNumber"),
                OffsetDateTime.parse(value(entries, "verifiedAt"))
        ));
    }

    @Override
    public void deleteVerifiedSignup(String verificationToken) {
        stringRedisTemplate.delete(VERIFIED_SIGNUP_KEY_PREFIX + verificationToken);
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
