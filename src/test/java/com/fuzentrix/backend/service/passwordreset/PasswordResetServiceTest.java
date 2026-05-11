package com.fuzentrix.backend.service.passwordreset;

import com.fuzentrix.backend.dto.auth.PasswordResetCompleteRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpResponse;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpResponse;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.service.mail.OtpMailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private PasswordResetRedisStore passwordResetRedisStore;

    @Mock
    private PasswordResetRateLimitService passwordResetRateLimitService;

    @Mock
    private OtpMailService otpMailService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserSessionRepository userSessionRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private PasswordResetService passwordResetService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(passwordResetService, "otpSecret", "test-secret");
        ReflectionTestUtils.setField(passwordResetService, "otpExpirySeconds", 600L);
        ReflectionTestUtils.setField(passwordResetService, "resendCooldownSeconds", 60L);
        ReflectionTestUtils.setField(passwordResetService, "resetTokenExpirySeconds", 900L);
        ReflectionTestUtils.setField(passwordResetService, "maxOtpAttempts", 3);
    }

    @Test
    void requestOtpSendsMailForExistingUser() {
        PasswordResetRequestOtpRequest request = new PasswordResetRequestOtpRequest(" Student@Example.com ");
        User user = User.builder().email("student@example.com").build();

        doNothing().when(passwordResetRateLimitService).enforceOtpRequestLimits("127.0.0.1", "student@example.com");
        when(passwordResetRedisStore.tryAcquireOtpCooldown("student@example.com", Duration.ofSeconds(60))).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("student@example.com")).thenReturn(Optional.of(user));

        PasswordResetRequestOtpResponse response = passwordResetService.requestOtp(request, "127.0.0.1");

        assertEquals("st****@example.com", response.getMaskedEmail());
        assertEquals(60L, response.getResendCooldownSeconds());
        assertEquals(600L, response.getOtpExpiresInSeconds());

        ArgumentCaptor<PasswordResetChallengeState> challengeCaptor = ArgumentCaptor.forClass(PasswordResetChallengeState.class);
        verify(passwordResetRedisStore).saveOtpChallenge(eq("student@example.com"), challengeCaptor.capture(), eq(Duration.ofSeconds(600)));
        assertEquals("student@example.com", challengeCaptor.getValue().email());
        verify(otpMailService).sendPasswordResetOtpEmail(eq("student@example.com"), any(), eq(600L));
    }

    @Test
    void requestOtpReturnsGenericSuccessForUnknownUser() {
        PasswordResetRequestOtpRequest request = new PasswordResetRequestOtpRequest("missing@example.com");

        doNothing().when(passwordResetRateLimitService).enforceOtpRequestLimits("127.0.0.1", "missing@example.com");
        when(passwordResetRedisStore.tryAcquireOtpCooldown("missing@example.com", Duration.ofSeconds(60))).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        PasswordResetRequestOtpResponse response = passwordResetService.requestOtp(request, "127.0.0.1");

        assertEquals("mi****@example.com", response.getMaskedEmail());
        verify(otpMailService, never()).sendPasswordResetOtpEmail(any(), any(), anyLong());
        verify(passwordResetRedisStore, never()).saveOtpChallenge(any(), any(), any());
    }

    @Test
    void verifyOtpReturnsResetTokenWhenOtpMatches() {
        PasswordResetVerifyOtpRequest request = new PasswordResetVerifyOtpRequest("student@example.com", "482931");
        PasswordResetChallengeState challengeState = new PasswordResetChallengeState(
                "student@example.com",
                hash("student@example.com", "482931"),
                OffsetDateTime.now(),
                OffsetDateTime.now().plusMinutes(10),
                OffsetDateTime.now()
        );

        when(passwordResetRedisStore.findOtpChallenge("student@example.com")).thenReturn(Optional.of(challengeState));
        when(passwordResetRedisStore.getOtpAttempts("student@example.com")).thenReturn(0L);

        PasswordResetVerifyOtpResponse response = passwordResetService.verifyOtp(request);

        assertEquals(900L, response.getExpiresInSeconds());
        verify(passwordResetRedisStore).saveVerifiedReset(any(), any(), eq(Duration.ofSeconds(900)));
        verify(passwordResetRedisStore).clearOtpState("student@example.com");
    }

    @Test
    void completeResetUpdatesPasswordAndRevokesSessions() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).email("student@example.com").passwordHash("old").build();
        when(passwordResetRedisStore.findVerifiedReset("reset-token")).thenReturn(
                Optional.of(new VerifiedPasswordResetState("student@example.com", OffsetDateTime.now()))
        );
        when(userRepository.findByEmailIgnoreCase("student@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("StrongPass1!")).thenReturn("encoded-password");

        passwordResetService.completeReset(new PasswordResetCompleteRequest("reset-token", "StrongPass1!"));

        assertEquals("encoded-password", user.getPasswordHash());
        verify(userRepository).save(user);
        verify(userSessionRepository).revokeAllSessionsForUser(userId);
        verify(passwordResetRedisStore).deleteVerifiedReset("reset-token");
    }

    @Test
    void verifyOtpRejectsInvalidCode() {
        PasswordResetVerifyOtpRequest request = new PasswordResetVerifyOtpRequest("student@example.com", "000000");
        PasswordResetChallengeState challengeState = new PasswordResetChallengeState(
                "student@example.com",
                hash("student@example.com", "482931"),
                OffsetDateTime.now(),
                OffsetDateTime.now().plusMinutes(10),
                OffsetDateTime.now()
        );

        when(passwordResetRedisStore.findOtpChallenge("student@example.com")).thenReturn(Optional.of(challengeState));
        when(passwordResetRedisStore.getOtpAttempts("student@example.com")).thenReturn(0L);
        when(passwordResetRedisStore.incrementOtpAttempts("student@example.com", Duration.ofSeconds(600))).thenReturn(1L);

        assertThrows(BadRequestException.class, () -> passwordResetService.verifyOtp(request));
        verify(passwordResetRedisStore, never()).saveVerifiedReset(any(), any(), any());
    }

    private String hash(String email, String otp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest((email + ":" + otp + ":" + "test-secret")
                    .getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
