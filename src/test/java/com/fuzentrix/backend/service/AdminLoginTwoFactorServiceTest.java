package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.auth.LoginResendOtpRequest;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.mail.MailDeliveryException;
import com.fuzentrix.backend.service.mail.OtpMailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminLoginTwoFactorServiceTest {

    private static final String CHALLENGE_PREFIX = "lms:login-2fa:challenge:";
    private static final String ATTEMPTS_PREFIX = "lms:login-2fa:attempts:";
    private static final String COOLDOWN_PREFIX = "lms:login-2fa:cooldown:";
    private static final String ACTIVE_PREFIX = "lms:login-2fa:active:";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Mock
    private OtpMailService otpMailService;

    @Mock
    private UserRepository userRepository;

    private AdminLoginTwoFactorService service;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        service = new AdminLoginTwoFactorService(redisTemplate, otpMailService, userRepository);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "secret", "test-secret");
        ReflectionTestUtils.setField(service, "otpExpirySeconds", 300L);
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 60L);
        ReflectionTestUtils.setField(service, "maxAttempts", 5);
        ReflectionTestUtils.setField(service, "userMaxPerWindow", 5);
        ReflectionTestUtils.setField(service, "ipMaxPerWindow", 20);
        ReflectionTestUtils.setField(service, "rateLimitWindowSeconds", 900L);
    }

    @Test
    void requiresTwoFactorReturnsFalseWhenFeatureIsDisabled() {
        ReflectionTestUtils.setField(service, "enabled", false);
        User admin = userWithRole("ADMIN");
        User superAdmin = userWithRole("SUPER_ADMIN");

        assertFalse(service.requiresTwoFactor(admin));
        assertFalse(service.requiresTwoFactor(superAdmin));
    }

    @Test
    void requiresTwoFactorReturnsTrueForAdminRolesWhenFeatureIsEnabled() {
        assertTrue(service.requiresTwoFactor(userWithRole("ADMIN")));
        assertTrue(service.requiresTwoFactor(userWithRole("SUPER_ADMIN")));
        assertFalse(service.requiresTwoFactor(userWithRole("STUDENT")));
    }

    @Test
    void requestLoginOtpRejectsCallsWhenFeatureIsDisabled() {
        ReflectionTestUtils.setField(service, "enabled", false);
        User admin = userWithRole("ADMIN");

        assertThrows(BadRequestException.class, () -> service.requestLoginOtp(admin, "127.0.0.1"));
        verify(otpMailService, never())
                .sendAdminLoginOtpEmail(anyString(), anyString(), any(Long.class));
    }

    @Test
    void requestLoginOtpRejectsAccountsOverTheIssuanceLimit() {
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email("admin@example.com")
                .passwordHash("hash")
                .build();
        when(valueOperations.increment("lms:login-2fa:ratelimit:user:" + userId))
                .thenReturn(6L);

        assertThrows(
                TooManyRequestsException.class,
                () -> service.requestLoginOtp(user, "127.0.0.1")
        );

        verify(otpMailService, never())
                .sendAdminLoginOtpEmail(anyString(), anyString(), any(Long.class));
        verify(hashOperations, never()).putAll(anyString(), any());
    }

    @Test
    void resendFailureRestoresPreviousChallengeAndCooldown() {
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);

        UUID userId = UUID.randomUUID();
        String challengeToken = "challenge-token";
        String email = "admin@example.com";
        OffsetDateTime now = OffsetDateTime.now();
        Map<Object, Object> storedChallenge = new HashMap<>();
        storedChallenge.put("userId", userId.toString());
        storedChallenge.put("email", email);
        storedChallenge.put("otpHash", "previous-hash");
        storedChallenge.put("passwordHashSnapshot", "password-hash");
        storedChallenge.put("createdAt", now.minusSeconds(30).toString());
        storedChallenge.put("expiresAt", now.plusSeconds(270).toString());
        storedChallenge.put("lastSentAt", now.minusSeconds(30).toString());

        when(hashOperations.entries(CHALLENGE_PREFIX + challengeToken))
                .thenReturn(storedChallenge);
        when(valueOperations.get(ACTIVE_PREFIX + userId)).thenReturn(challengeToken);
        when(redisTemplate.getExpire(COOLDOWN_PREFIX + challengeToken, TimeUnit.SECONDS))
                .thenReturn(0L);
        doThrow(new MailDeliveryException("mail unavailable"))
                .when(otpMailService)
                .sendAdminLoginOtpEmail(eq(email), anyString(), eq(300L));

        LoginResendOtpRequest request = new LoginResendOtpRequest();
        request.setChallengeToken(challengeToken);

        assertThrows(ServiceUnavailableException.class, () -> service.resendLoginOtp(request));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> stateCaptor = ArgumentCaptor.forClass(Map.class);
        verify(hashOperations, org.mockito.Mockito.times(2))
                .putAll(eq(CHALLENGE_PREFIX + challengeToken), stateCaptor.capture());
        List<Map<String, String>> savedStates = stateCaptor.getAllValues();
        assertEquals("previous-hash", savedStates.get(1).get("otpHash"));
        verify(redisTemplate).delete(COOLDOWN_PREFIX + challengeToken);
        verify(redisTemplate, never()).delete(ATTEMPTS_PREFIX + challengeToken);
    }

    private User userWithRole(String roleName) {
        return User.builder()
                .id(UUID.randomUUID())
                .email("admin@example.com")
                .passwordHash("hash")
                .roles(Set.of(Role.builder().name(roleName).build()))
                .build();
    }
}
