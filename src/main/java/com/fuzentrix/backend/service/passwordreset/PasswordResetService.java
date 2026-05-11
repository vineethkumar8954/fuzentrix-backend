package com.fuzentrix.backend.service.passwordreset;

import com.fuzentrix.backend.dto.auth.PasswordResetCompleteRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpResponse;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpResponse;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.service.mail.MailDeliveryException;
import com.fuzentrix.backend.service.mail.OtpMailService;
import com.fuzentrix.backend.util.IdentityNormalizationUtil;
import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetService {

    private static final SecureRandom OTP_RANDOM = new SecureRandom();
    private static final String GENERIC_REQUEST_MESSAGE = "If an account exists for this email, we have sent a verification code.";

    private final PasswordResetRedisStore passwordResetRedisStore;
    private final PasswordResetRateLimitService passwordResetRateLimitService;
    private final OtpMailService otpMailService;
    private final UserRepository userRepository;
    private final UserSessionRepository userSessionRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.password-reset.secret}")
    private String otpSecret;

    @Value("${app.password-reset.expiry-seconds:600}")
    private long otpExpirySeconds;

    @Value("${app.password-reset.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds;

    @Value("${app.password-reset.reset-token-expiry-seconds:900}")
    private long resetTokenExpirySeconds;

    @Value("${app.password-reset.max-attempts:3}")
    private int maxOtpAttempts;

    public PasswordResetRequestOtpResponse requestOtp(PasswordResetRequestOtpRequest request, String clientIpAddress) {
        String normalizedEmail = IdentityNormalizationUtil.normalizeEmail(request.getEmail());
        String normalizedIpAddress = normalizeIpAddress(clientIpAddress);
        String maskedEmail = LogMaskingUtil.maskEmail(normalizedEmail);

        try {
            passwordResetRateLimitService.enforceOtpRequestLimits(normalizedIpAddress, normalizedEmail);

            boolean cooldownAcquired = passwordResetRedisStore.tryAcquireOtpCooldown(
                    normalizedEmail,
                    Duration.ofSeconds(resendCooldownSeconds)
            );
            long cooldownSeconds = cooldownAcquired
                    ? resendCooldownSeconds
                    : Math.max(1, passwordResetRedisStore.getOtpCooldownSeconds(normalizedEmail));

            Optional<User> userOptional = userRepository.findByEmailIgnoreCase(normalizedEmail);
            if (userOptional.isEmpty() || !Boolean.TRUE.equals(userOptional.get().getIsActive())) {
                log.info("Password reset requested for non-resettable email={}", maskedEmail);
                return new PasswordResetRequestOtpResponse(
                        maskedEmail,
                        cooldownSeconds,
                        otpExpirySeconds
                );
            }

            if (!cooldownAcquired) {
                log.info("Password reset request reused cooldown email={} ip={}", maskedEmail, normalizedIpAddress);
                return new PasswordResetRequestOtpResponse(
                        maskedEmail,
                        cooldownSeconds,
                        otpExpirySeconds
                );
            }

            String otp = generateOtp();
            OffsetDateTime now = OffsetDateTime.now();
            PasswordResetChallengeState challengeState = new PasswordResetChallengeState(
                    normalizedEmail,
                    hashOtp(normalizedEmail, otp),
                    now,
                    now.plusSeconds(otpExpirySeconds),
                    now
            );

            passwordResetRedisStore.clearOtpAttempts(normalizedEmail);
            passwordResetRedisStore.saveOtpChallenge(normalizedEmail, challengeState, Duration.ofSeconds(otpExpirySeconds));

            try {
                otpMailService.sendPasswordResetOtpEmail(normalizedEmail, otp, otpExpirySeconds);
            } catch (MailDeliveryException ex) {
                passwordResetRedisStore.clearOtpState(normalizedEmail);
                log.error("Password reset email delivery failed for email={}", maskedEmail, ex);
                throw new ServiceUnavailableException("Unable to send password reset code right now. Please try again later.", ex);
            }

            log.info("Password reset OTP requested email={} ip={}", maskedEmail, normalizedIpAddress);

            return new PasswordResetRequestOtpResponse(
                    maskedEmail,
                    resendCooldownSeconds,
                    otpExpirySeconds
            );
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during password reset request for email={}", maskedEmail, ex);
            throw new ServiceUnavailableException("Unable to process password reset right now. Please try again later.", ex);
        }
    }

    public String getGenericRequestMessage() {
        return GENERIC_REQUEST_MESSAGE;
    }

    public PasswordResetVerifyOtpResponse verifyOtp(PasswordResetVerifyOtpRequest request) {
        String normalizedEmail = IdentityNormalizationUtil.normalizeEmail(request.getEmail());

        try {
            PasswordResetChallengeState challengeState = passwordResetRedisStore.findOtpChallenge(normalizedEmail)
                    .orElseThrow(() -> new BadRequestException("OTP has expired or was not requested"));

            long attemptsUsed = passwordResetRedisStore.getOtpAttempts(normalizedEmail);
            if (attemptsUsed >= maxOtpAttempts) {
                passwordResetRedisStore.clearOtpState(normalizedEmail);
                throw new BadRequestException("Too many OTP attempts. Please request a new code.");
            }

            String expectedHash = hashOtp(normalizedEmail, request.getOtp());
            if (!expectedHash.equals(challengeState.otpHash())) {
                long updatedAttempts = passwordResetRedisStore.incrementOtpAttempts(
                        normalizedEmail,
                        Duration.ofSeconds(otpExpirySeconds)
                );
                log.warn(
                        "Password reset OTP verification failed email={} attempt={}",
                        LogMaskingUtil.maskEmail(normalizedEmail),
                        updatedAttempts
                );

                if (updatedAttempts >= maxOtpAttempts) {
                    passwordResetRedisStore.clearOtpState(normalizedEmail);
                    throw new BadRequestException("Too many OTP attempts. Please request a new code.");
                }

                throw new BadRequestException("Invalid OTP");
            }

            String resetToken = UUID.randomUUID().toString();
            passwordResetRedisStore.saveVerifiedReset(
                    resetToken,
                    new VerifiedPasswordResetState(normalizedEmail, OffsetDateTime.now()),
                    Duration.ofSeconds(resetTokenExpirySeconds)
            );
            passwordResetRedisStore.clearOtpState(normalizedEmail);

            log.info("Password reset OTP verified email={}", LogMaskingUtil.maskEmail(normalizedEmail));

            return new PasswordResetVerifyOtpResponse(resetToken, resetTokenExpirySeconds);
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during password reset verification for email={}", LogMaskingUtil.maskEmail(normalizedEmail), ex);
            throw new ServiceUnavailableException("Unable to verify password reset code right now. Please try again later.", ex);
        }
    }

    @Transactional
    public void completeReset(PasswordResetCompleteRequest request) {
        VerifiedPasswordResetState verifiedPasswordResetState = getVerifiedReset(request.getResetToken());
        String normalizedEmail = verifiedPasswordResetState.email();

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BadRequestException("Reset token is invalid or expired"));
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            deleteVerifiedReset(request.getResetToken());
            throw new BadRequestException("Password reset is not available for this account");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
        userSessionRepository.revokeAllSessionsForUser(user.getId());
        deleteVerifiedReset(request.getResetToken());

        log.info("Password reset completed email={}", LogMaskingUtil.maskEmail(normalizedEmail));
    }

    private VerifiedPasswordResetState getVerifiedReset(String resetToken) {
        try {
            return passwordResetRedisStore.findVerifiedReset(resetToken)
                    .orElseThrow(() -> new BadRequestException("Reset token is invalid or expired"));
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during password reset token lookup token={}", resetToken, ex);
            throw new ServiceUnavailableException("Unable to validate password reset right now. Please try again later.", ex);
        }
    }

    private void deleteVerifiedReset(String resetToken) {
        try {
            passwordResetRedisStore.deleteVerifiedReset(resetToken);
        } catch (DataAccessException ex) {
            log.error("Redis unavailable while deleting password reset token token={}", resetToken, ex);
            throw new ServiceUnavailableException("Unable to finalize password reset right now. Please try again later.", ex);
        }
    }

    private String generateOtp() {
        return String.format("%06d", OTP_RANDOM.nextInt(1_000_000));
    }

    private String hashOtp(String normalizedEmail, String otp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String raw = normalizedEmail + ":" + otp + ":" + otpSecret;
            byte[] hashBytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    private String normalizeIpAddress(String clientIpAddress) {
        if (clientIpAddress == null || clientIpAddress.isBlank()) {
            return "unknown";
        }
        return clientIpAddress.trim();
    }
}
