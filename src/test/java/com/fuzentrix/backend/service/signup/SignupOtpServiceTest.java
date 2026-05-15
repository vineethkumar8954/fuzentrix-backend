package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.dto.auth.RequestOtpResponse;
import com.fuzentrix.backend.dto.auth.SignupOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpResponse;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.mail.OtpMailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupOtpServiceTest {

    @Mock
    private SignupRedisStore signupRedisStore;

    @Mock
    private SignupRateLimitService signupRateLimitService;

    @Mock
    private OtpMailService otpMailService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @InjectMocks
    private SignupOtpService signupOtpService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(signupOtpService, "otpSecret", "test-secret");
        ReflectionTestUtils.setField(signupOtpService, "otpExpirySeconds", 600L);
        ReflectionTestUtils.setField(signupOtpService, "resendCooldownSeconds", 60L);
        ReflectionTestUtils.setField(signupOtpService, "verificationTokenExpirySeconds", 900L);
        ReflectionTestUtils.setField(signupOtpService, "maxOtpAttempts", 3);
    }

    @Test
    void requestOtpStoresChallengeAndSendsMail() {
        SignupOtpRequest request = new SignupOtpRequest(" Student@Example.com ", "09876543210");

        when(userRepository.existsByEmailIgnoreCase("student@example.com")).thenReturn(false);
        when(userProfileRepository.existsByMobileNumber("+919876543210")).thenReturn(false);
        when(signupRedisStore.tryAcquireOtpCooldown("student@example.com", Duration.ofSeconds(60))).thenReturn(true);
        doNothing().when(signupRateLimitService).enforceOtpRequestLimits("127.0.0.1", "student@example.com", "+919876543210");

        RequestOtpResponse response = signupOtpService.requestOtp(request, "127.0.0.1");

        assertEquals("st****@example.com", response.getMaskedEmail());
        assertEquals(60L, response.getResendCooldownSeconds());
        assertEquals(600L, response.getOtpExpiresInSeconds());

        ArgumentCaptor<OtpChallengeState> challengeCaptor = ArgumentCaptor.forClass(OtpChallengeState.class);
        verify(signupRedisStore).saveOtpChallenge(eq("student@example.com"), challengeCaptor.capture(), eq(Duration.ofSeconds(600)));
        assertEquals("student@example.com", challengeCaptor.getValue().email());
        assertEquals("+919876543210", challengeCaptor.getValue().mobileNumber());
        verify(otpMailService).sendSignupOtpEmail(eq("student@example.com"), any(), eq(600L));
    }

    @Test
    void requestOtpRejectsExistingEmail() {
        SignupOtpRequest request = new SignupOtpRequest("student@example.com", "9876543210");

        doNothing().when(signupRateLimitService).enforceOtpRequestLimits("127.0.0.1", "student@example.com", "+919876543210");
        when(userRepository.existsByEmailIgnoreCase("student@example.com")).thenReturn(true);

        assertThrows(ConflictException.class, () -> signupOtpService.requestOtp(request, "127.0.0.1"));
        verify(signupRedisStore, never()).saveOtpChallenge(any(), any(), any());
    }

    @Test
    void verifyOtpReturnsVerificationTokenWhenOtpMatches() {
        VerifyOtpRequest request = new VerifyOtpRequest("student@example.com", "9876543210", "482931");
        OtpChallengeState challengeState = new OtpChallengeState(
                "student@example.com",
                "+919876543210",
                hash("student@example.com", "+919876543210", "482931"),
                OffsetDateTime.now(),
                OffsetDateTime.now().plusMinutes(10),
                OffsetDateTime.now()
        );

        when(signupRedisStore.findOtpChallenge("student@example.com")).thenReturn(Optional.of(challengeState));
        when(signupRedisStore.getOtpAttempts("student@example.com")).thenReturn(0L);

        VerifyOtpResponse response = signupOtpService.verifyOtp(request);

        assertEquals(900L, response.getExpiresInSeconds());
        verify(signupRedisStore).saveVerifiedSignup(any(), any(), eq(Duration.ofSeconds(900)));
        verify(signupRedisStore).clearOtpState("student@example.com");
    }

    @Test
    void verifyOtpRejectsInvalidCode() {
        VerifyOtpRequest request = new VerifyOtpRequest("student@example.com", "9876543210", "000000");
        OtpChallengeState challengeState = new OtpChallengeState(
                "student@example.com",
                "+919876543210",
                hash("student@example.com", "+919876543210", "482931"),
                OffsetDateTime.now(),
                OffsetDateTime.now().plusMinutes(10),
                OffsetDateTime.now()
        );

        when(signupRedisStore.findOtpChallenge("student@example.com")).thenReturn(Optional.of(challengeState));
        when(signupRedisStore.getOtpAttempts("student@example.com")).thenReturn(0L);
        when(signupRedisStore.incrementOtpAttempts("student@example.com", Duration.ofSeconds(600))).thenReturn(1L);

        assertThrows(BadRequestException.class, () -> signupOtpService.verifyOtp(request));
        verify(signupRedisStore, never()).saveVerifiedSignup(any(), any(), any());
    }

    private String hash(String email, String mobile, String otp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest((email + ":" + mobile + ":" + otp + ":" + "test-secret")
                    .getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
