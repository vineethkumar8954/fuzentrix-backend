package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.auth.LoginResendOtpRequest;
import com.fuzentrix.backend.dto.auth.LoginResponse;
import com.fuzentrix.backend.dto.auth.LoginVerifyOtpRequest;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.mail.MailDeliveryException;
import com.fuzentrix.backend.service.mail.OtpMailService;
import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminLoginTwoFactorService {

    private static final String CHALLENGE_KEY_PREFIX = "lms:login-2fa:challenge:";
    private static final String ATTEMPTS_KEY_PREFIX = "lms:login-2fa:attempts:";
    private static final String COOLDOWN_KEY_PREFIX = "lms:login-2fa:cooldown:";
    private static final String ACTIVE_CHALLENGE_KEY_PREFIX = "lms:login-2fa:active:";
    private static final String USER_RATE_LIMIT_KEY_PREFIX = "lms:login-2fa:ratelimit:user:";
    private static final String IP_RATE_LIMIT_KEY_PREFIX = "lms:login-2fa:ratelimit:ip:";
    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    private final StringRedisTemplate stringRedisTemplate;
    private final OtpMailService otpMailService;
    private final UserRepository userRepository;

    @Value("${app.admin-login-2fa.enabled:false}")
    private boolean enabled;

    @Value("${app.admin-login-2fa.secret}")
    private String secret;

    @Value("${app.admin-login-2fa.expiry-seconds:300}")
    private long otpExpirySeconds;

    @Value("${app.admin-login-2fa.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds;

    @Value("${app.admin-login-2fa.max-attempts:5}")
    private int maxAttempts;

    @Value("${app.admin-login-2fa.rate-limit.user-max-per-window:5}")
    private int userMaxPerWindow;

    @Value("${app.admin-login-2fa.rate-limit.ip-max-per-window:20}")
    private int ipMaxPerWindow;

    @Value("${app.admin-login-2fa.rate-limit.window-seconds:900}")
    private long rateLimitWindowSeconds;

    public boolean requiresTwoFactor(User user) {
        return enabled && user.getRoles().stream()
                .anyMatch(role -> "ADMIN".equals(role.getName()) || "SUPER_ADMIN".equals(role.getName()));
    }

    public LoginResponse requestLoginOtp(User user, String clientIpAddress) {
        ensureEnabled();

        String challengeToken = UUID.randomUUID().toString();
        String otp = generateOtp();
        OffsetDateTime now = OffsetDateTime.now();

        LoginChallengeState challengeState = new LoginChallengeState(
                user.getId().toString(),
                user.getEmail(),
                hashOtp(user.getEmail(), otp),
                user.getPasswordHash(),
                now,
                now.plusSeconds(otpExpirySeconds),
                now
        );

        try {
            enforceOtpRequestLimits(user.getId(), normalizeIpAddress(clientIpAddress));
            invalidateActiveChallenge(user.getId());
            saveChallenge(challengeToken, challengeState);
            clearAttempts(challengeToken);
            setCooldown(challengeToken, Duration.ofSeconds(resendCooldownSeconds));

            try {
                otpMailService.sendAdminLoginOtpEmail(user.getEmail(), otp, otpExpirySeconds);
            } catch (MailDeliveryException ex) {
                clearChallengeState(challengeToken);
                throw new ServiceUnavailableException("Unable to send login OTP right now. Please try again later.", ex);
            }

            log.info("Admin login OTP requested for {}", LogMaskingUtil.maskEmail(user.getEmail()));
            return buildResponse(challengeToken, user.getEmail());
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during admin login OTP request for {}", LogMaskingUtil.maskEmail(user.getEmail()), ex);
            throw new ServiceUnavailableException("Unable to process login OTP right now. Please try again later.", ex);
        }
    }

    public LoginResponse resendLoginOtp(LoginResendOtpRequest request) {
        ensureEnabled();

        String challengeToken = request.getChallengeToken();
        try {
            LoginChallengeState currentState = findChallenge(challengeToken)
                    .orElseThrow(() -> new BadRequestException("Login OTP challenge is invalid or expired"));

            long secondsRemaining = getCooldownSeconds(challengeToken);
            if (secondsRemaining > 0) {
                throw new BadRequestException(
                        "OTP already sent. Please wait " + Math.max(1, secondsRemaining) + " seconds before retrying."
                );
            }

            String otp = generateOtp();
            OffsetDateTime now = OffsetDateTime.now();
            LoginChallengeState updatedState = new LoginChallengeState(
                    currentState.userId(),
                    currentState.email(),
                    hashOtp(currentState.email(), otp),
                    currentState.passwordHashSnapshot(),
                    now,
                    now.plusSeconds(otpExpirySeconds),
                    now
            );

            saveChallenge(challengeToken, updatedState);
            setCooldown(challengeToken, Duration.ofSeconds(resendCooldownSeconds));

            try {
                otpMailService.sendAdminLoginOtpEmail(currentState.email(), otp, otpExpirySeconds);
            } catch (MailDeliveryException ex) {
                saveChallenge(challengeToken, currentState);
                clearCooldown(challengeToken);
                throw new ServiceUnavailableException("Unable to resend login OTP right now. Please try again later.", ex);
            }

            clearAttempts(challengeToken);
            log.info("Admin login OTP resent for {}", LogMaskingUtil.maskEmail(currentState.email()));
            return buildResponse(challengeToken, currentState.email());
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during admin login OTP resend challenge={}", challengeToken, ex);
            throw new ServiceUnavailableException("Unable to resend login OTP right now. Please try again later.", ex);
        }
    }

    public User verifyLoginOtp(LoginVerifyOtpRequest request) {
        ensureEnabled();

        try {
            LoginChallengeState challengeState = findChallenge(request.getChallengeToken())
                    .orElseThrow(() -> new BadRequestException("Login OTP challenge is invalid or expired"));

            if (challengeState.expiresAt().isBefore(OffsetDateTime.now())) {
                clearChallengeState(request.getChallengeToken());
                throw new BadRequestException("OTP has expired. Please sign in again.");
            }

            long attemptsUsed = getAttempts(request.getChallengeToken());
            if (attemptsUsed >= maxAttempts) {
                clearChallengeState(request.getChallengeToken());
                throw new BadRequestException("Too many OTP attempts. Please sign in again.");
            }

            String expectedHash = hashOtp(challengeState.email(), request.getOtp());
            if (!expectedHash.equals(challengeState.otpHash())) {
                long updatedAttempts = incrementAttempts(request.getChallengeToken(), Duration.ofSeconds(otpExpirySeconds));
                if (updatedAttempts >= maxAttempts) {
                    clearChallengeState(request.getChallengeToken());
                    throw new BadRequestException("Too many OTP attempts. Please sign in again.");
                }
                throw new BadRequestException("Invalid OTP");
            }

            clearChallengeState(request.getChallengeToken());

            User user = userRepository.findByIdWithAuthorities(UUID.fromString(challengeState.userId()))
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));

            if (!Boolean.TRUE.equals(user.getIsActive())) {
                throw new UnauthorizedException("User account is inactive");
            }
            if (!challengeState.email().equalsIgnoreCase(user.getEmail())) {
                throw new UnauthorizedException("Login OTP challenge no longer matches this account");
            }
            if (!challengeState.passwordHashSnapshot().equals(user.getPasswordHash())) {
                throw new UnauthorizedException("Password changed. Please sign in again.");
            }

            return user;
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during admin login OTP verification challenge={}", request.getChallengeToken(), ex);
            throw new ServiceUnavailableException("Unable to verify login OTP right now. Please try again later.", ex);
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid login OTP challenge", ex);
        }
    }

    private void ensureEnabled() {
        if (!enabled) {
            throw new BadRequestException("Admin login 2FA is disabled");
        }
    }

    private LoginResponse buildResponse(String challengeToken, String email) {
        return LoginResponse.builder()
                .twoFactorRequired(true)
                .challengeToken(challengeToken)
                .maskedEmail(LogMaskingUtil.maskEmail(email))
                .resendCooldownSeconds(resendCooldownSeconds)
                .otpExpirySeconds(otpExpirySeconds)
                .build();
    }

    private void saveChallenge(String challengeToken, LoginChallengeState challengeState) {
        String key = CHALLENGE_KEY_PREFIX + challengeToken;
        Map<String, String> values = Map.of(
                "userId", challengeState.userId(),
                "email", challengeState.email(),
                "otpHash", challengeState.otpHash(),
                "passwordHashSnapshot", challengeState.passwordHashSnapshot(),
                "createdAt", challengeState.createdAt().toString(),
                "expiresAt", challengeState.expiresAt().toString(),
                "lastSentAt", challengeState.lastSentAt().toString()
        );
        stringRedisTemplate.opsForHash().putAll(key, values);
        stringRedisTemplate.expire(key, Duration.ofSeconds(otpExpirySeconds));
        stringRedisTemplate.opsForValue().set(
                ACTIVE_CHALLENGE_KEY_PREFIX + challengeState.userId(),
                challengeToken,
                Duration.ofSeconds(otpExpirySeconds)
        );
    }

    private java.util.Optional<LoginChallengeState> findChallenge(String challengeToken) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(CHALLENGE_KEY_PREFIX + challengeToken);
        if (entries == null || entries.isEmpty()) {
            return java.util.Optional.empty();
        }
        LoginChallengeState state = new LoginChallengeState(
                stringValue(entries.get("userId")),
                stringValue(entries.get("email")),
                stringValue(entries.get("otpHash")),
                stringValue(entries.get("passwordHashSnapshot")),
                OffsetDateTime.parse(stringValue(entries.get("createdAt"))),
                OffsetDateTime.parse(stringValue(entries.get("expiresAt"))),
                OffsetDateTime.parse(stringValue(entries.get("lastSentAt")))
        );
        String activeChallenge = stringRedisTemplate.opsForValue()
                .get(ACTIVE_CHALLENGE_KEY_PREFIX + state.userId());
        if (!challengeToken.equals(activeChallenge)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(state);
    }

    private void clearChallengeState(String challengeToken) {
        Object userId = stringRedisTemplate.opsForHash()
                .get(CHALLENGE_KEY_PREFIX + challengeToken, "userId");
        stringRedisTemplate.delete(CHALLENGE_KEY_PREFIX + challengeToken);
        stringRedisTemplate.delete(ATTEMPTS_KEY_PREFIX + challengeToken);
        stringRedisTemplate.delete(COOLDOWN_KEY_PREFIX + challengeToken);
        if (userId != null) {
            String activeKey = ACTIVE_CHALLENGE_KEY_PREFIX + userId;
            String activeChallenge = stringRedisTemplate.opsForValue().get(activeKey);
            if (challengeToken.equals(activeChallenge)) {
                stringRedisTemplate.delete(activeKey);
            }
        }
    }

    private void invalidateActiveChallenge(UUID userId) {
        String activeKey = ACTIVE_CHALLENGE_KEY_PREFIX + userId;
        String activeChallenge = stringRedisTemplate.opsForValue().get(activeKey);
        if (activeChallenge != null) {
            clearChallengeState(activeChallenge);
        }
        stringRedisTemplate.delete(activeKey);
    }

    private void clearAttempts(String challengeToken) {
        stringRedisTemplate.delete(ATTEMPTS_KEY_PREFIX + challengeToken);
    }

    private long getAttempts(String challengeToken) {
        String value = stringRedisTemplate.opsForValue().get(ATTEMPTS_KEY_PREFIX + challengeToken);
        if (value == null || value.isBlank()) {
            return 0L;
        }
        return Long.parseLong(value);
    }

    private long incrementAttempts(String challengeToken, Duration ttl) {
        String key = ATTEMPTS_KEY_PREFIX + challengeToken;
        Long updated = stringRedisTemplate.opsForValue().increment(key);
        stringRedisTemplate.expire(key, ttl);
        return updated == null ? 0L : updated;
    }

    private void setCooldown(String challengeToken, Duration ttl) {
        stringRedisTemplate.opsForValue().set(COOLDOWN_KEY_PREFIX + challengeToken, "1", ttl);
    }

    private void clearCooldown(String challengeToken) {
        stringRedisTemplate.delete(COOLDOWN_KEY_PREFIX + challengeToken);
    }

    private long getCooldownSeconds(String challengeToken) {
        Long ttl = stringRedisTemplate.getExpire(COOLDOWN_KEY_PREFIX + challengeToken, TimeUnit.SECONDS);
        if (ttl == null || ttl < 0) {
            return 0L;
        }
        return ttl;
    }

    private String generateOtp() {
        return String.format("%06d", OTP_RANDOM.nextInt(1_000_000));
    }

    private String hashOtp(String email, String otp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String raw = email + ":" + otp + ":" + secret;
            byte[] hashBytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private void enforceOtpRequestLimits(UUID userId, String ipAddress) {
        Duration window = Duration.ofSeconds(rateLimitWindowSeconds);
        long userCount = incrementRateLimit(USER_RATE_LIMIT_KEY_PREFIX + userId, window);
        if (userCount > userMaxPerWindow) {
            throw new TooManyRequestsException(
                    "Too many login verification requests for this account. Please try again later."
            );
        }

        long ipCount = incrementRateLimit(IP_RATE_LIMIT_KEY_PREFIX + ipAddress, window);
        if (ipCount > ipMaxPerWindow) {
            throw new TooManyRequestsException(
                    "Too many login verification requests from this network. Please try again later."
            );
        }
    }

    private long incrementRateLimit(String key, Duration ttl) {
        Long updated = stringRedisTemplate.opsForValue().increment(key);
        if (updated != null && updated == 1L) {
            stringRedisTemplate.expire(key, ttl);
        }
        return updated == null ? 0L : updated;
    }

    private String normalizeIpAddress(String ipAddress) {
        return ipAddress == null || ipAddress.isBlank() ? "unknown" : ipAddress.trim();
    }

    private record LoginChallengeState(
            String userId,
            String email,
            String otpHash,
            String passwordHashSnapshot,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            OffsetDateTime lastSentAt
    ) {
    }
}
