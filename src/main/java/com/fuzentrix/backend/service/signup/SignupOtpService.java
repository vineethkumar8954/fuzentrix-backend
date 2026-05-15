package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.dto.auth.RequestOtpResponse;
import com.fuzentrix.backend.dto.auth.SignupOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpResponse;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.mail.MailDeliveryException;
import com.fuzentrix.backend.service.mail.OtpMailService;
import com.fuzentrix.backend.util.IdentityNormalizationUtil;
import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SignupOtpService {

    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    private final SignupRedisStore signupRedisStore;
    private final SignupRateLimitService signupRateLimitService;
    private final OtpMailService otpMailService;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;

    @Value("${app.otp.secret}")
    private String otpSecret;

    @Value("${app.otp.expiry-seconds:600}")
    private long otpExpirySeconds;

    @Value("${app.otp.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds;

    @Value("${app.otp.verification-token-expiry-seconds:900}")
    private long verificationTokenExpirySeconds;

    @Value("${app.otp.max-attempts:3}")
    private int maxOtpAttempts;

    public RequestOtpResponse requestOtp(SignupOtpRequest request, String clientIpAddress) {
        String normalizedEmail = IdentityNormalizationUtil.normalizeEmail(request.getEmail());
        String normalizedMobile = IdentityNormalizationUtil.normalizeIndianMobile(request.getMobileNumber());
        String normalizedIpAddress = normalizeIpAddress(clientIpAddress);

        try {
            signupRateLimitService.enforceOtpRequestLimits(normalizedIpAddress, normalizedEmail, normalizedMobile);

            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw new ConflictException("Email is already registered");
            }
            if (userProfileRepository.existsByMobileNumber(normalizedMobile)) {
                throw new ConflictException("Mobile number is already registered");
            }

            boolean cooldownAcquired = signupRedisStore.tryAcquireOtpCooldown(
                    normalizedEmail,
                    Duration.ofSeconds(resendCooldownSeconds)
            );
            if (!cooldownAcquired) {
                long secondsRemaining = signupRedisStore.getOtpCooldownSeconds(normalizedEmail);
                throw new TooManyRequestsException(
                        "OTP already sent. Please wait " + Math.max(1, secondsRemaining) + " seconds before retrying."
                );
            }

            String otp = generateOtp();
            OffsetDateTime now = OffsetDateTime.now();
            OtpChallengeState challengeState = new OtpChallengeState(
                    normalizedEmail,
                    normalizedMobile,
                    hashOtp(normalizedEmail, normalizedMobile, otp),
                    now,
                    now.plusSeconds(otpExpirySeconds),
                    now
            );

            signupRedisStore.clearOtpAttempts(normalizedEmail);
            signupRedisStore.saveOtpChallenge(normalizedEmail, challengeState, Duration.ofSeconds(otpExpirySeconds));

            try {
                otpMailService.sendSignupOtpEmail(normalizedEmail, otp, otpExpirySeconds);
            } catch (MailDeliveryException ex) {
                signupRedisStore.clearOtpState(normalizedEmail);
                log.error("OTP email delivery failed for email={}", LogMaskingUtil.maskEmail(normalizedEmail), ex);
                throw new ServiceUnavailableException("Unable to send OTP right now. Please try again later.", ex);
            }

            log.info(
                    "OTP requested email={} mobile={} ip={}",
                    LogMaskingUtil.maskEmail(normalizedEmail),
                    LogMaskingUtil.maskMobile(normalizedMobile),
                    normalizedIpAddress
            );

            return new RequestOtpResponse(
                    LogMaskingUtil.maskEmail(normalizedEmail),
                    resendCooldownSeconds,
                    otpExpirySeconds
            );
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during OTP request for email={}", LogMaskingUtil.maskEmail(normalizedEmail), ex);
            throw new ServiceUnavailableException("Unable to process OTP right now. Please try again later.", ex);
        }
    }

    public VerifyOtpResponse verifyOtp(VerifyOtpRequest request) {
        String normalizedEmail = IdentityNormalizationUtil.normalizeEmail(request.getEmail());
        String normalizedMobile = IdentityNormalizationUtil.normalizeIndianMobile(request.getMobileNumber());

        try {
            OtpChallengeState challengeState = signupRedisStore.findOtpChallenge(normalizedEmail)
                    .orElseThrow(() -> new BadRequestException("OTP has expired or was not requested"));

            if (!challengeState.mobileNumber().equals(normalizedMobile)) {
                throw new BadRequestException("OTP request details do not match");
            }

            long attemptsUsed = signupRedisStore.getOtpAttempts(normalizedEmail);
            if (attemptsUsed >= maxOtpAttempts) {
                signupRedisStore.clearOtpState(normalizedEmail);
                throw new BadRequestException("Too many OTP attempts. Please request a new OTP.");
            }

            String expectedHash = hashOtp(normalizedEmail, normalizedMobile, request.getOtp());
            if (!expectedHash.equals(challengeState.otpHash())) {
                long updatedAttempts = signupRedisStore.incrementOtpAttempts(
                        normalizedEmail,
                        Duration.ofSeconds(otpExpirySeconds)
                );
                log.warn(
                        "OTP verification failed email={} attempt={}",
                        LogMaskingUtil.maskEmail(normalizedEmail),
                        updatedAttempts
                );

                if (updatedAttempts >= maxOtpAttempts) {
                    signupRedisStore.clearOtpState(normalizedEmail);
                    throw new BadRequestException("Too many OTP attempts. Please request a new OTP.");
                }

                throw new BadRequestException("Invalid OTP");
            }

            String verificationToken = UUID.randomUUID().toString();
            signupRedisStore.saveVerifiedSignup(
                    verificationToken,
                    new VerifiedSignupState(normalizedEmail, normalizedMobile, OffsetDateTime.now()),
                    Duration.ofSeconds(verificationTokenExpirySeconds)
            );
            signupRedisStore.clearOtpState(normalizedEmail);

            log.info(
                    "OTP verified email={} mobile={}",
                    LogMaskingUtil.maskEmail(normalizedEmail),
                    LogMaskingUtil.maskMobile(normalizedMobile)
            );

            return new VerifyOtpResponse(verificationToken, verificationTokenExpirySeconds);
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during OTP verification for email={}", LogMaskingUtil.maskEmail(normalizedEmail), ex);
            throw new ServiceUnavailableException("Unable to verify OTP right now. Please try again later.", ex);
        }
    }

    public VerifiedSignupState getVerifiedSignup(String verificationToken) {
        try {
            return signupRedisStore.findVerifiedSignup(verificationToken)
                    .orElseThrow(() -> new BadRequestException("Verification token is invalid or expired"));
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during verification token lookup token={}", verificationToken, ex);
            throw new ServiceUnavailableException("Unable to validate signup verification right now. Please try again later.", ex);
        }
    }

    public void deleteVerifiedSignup(String verificationToken) {
        try {
            signupRedisStore.deleteVerifiedSignup(verificationToken);
        } catch (DataAccessException ex) {
            log.error("Redis unavailable while deleting verification token token={}", verificationToken, ex);
            throw new ServiceUnavailableException("Unable to finalize signup right now. Please try again later.", ex);
        }
    }

    private String generateOtp() {
        return String.format("%06d", OTP_RANDOM.nextInt(1_000_000));
    }

    private String hashOtp(String normalizedEmail, String normalizedMobile, String otp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String raw = normalizedEmail + ":" + normalizedMobile + ":" + otp + ":" + otpSecret;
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
