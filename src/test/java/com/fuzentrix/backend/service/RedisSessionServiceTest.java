package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.repository.UserSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisSessionServiceTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private UserSessionRepository userSessionRepository;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private RedisSessionService redisSessionService;

    @Test
    void redisMissFallsBackToDatabaseAndRehydratesCache() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UserSession session = UserSession.builder()
                .id(sessionId)
                .expiresAt(OffsetDateTime.now().plusMinutes(5))
                .lastActivityAt(OffsetDateTime.now())
                .isRevoked(false)
                .build();

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("active-session:" + userId)).thenReturn(null);
        when(userSessionRepository.findActiveSessionByIdAndUserId(eq(sessionId), eq(userId), any()))
                .thenReturn(Optional.of(session));

        assertTrue(redisSessionService.isSessionActive(userId.toString(), sessionId.toString()));
        verify(valueOperations).set(eq("active-session:" + userId), eq(sessionId.toString()), anyLong(), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void redisMissWithNoDatabaseSessionReturnsFalse() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("active-session:" + userId)).thenReturn(null);
        when(userSessionRepository.findActiveSessionByIdAndUserId(eq(sessionId), eq(userId), any()))
                .thenReturn(Optional.empty());

        assertFalse(redisSessionService.isSessionActive(userId.toString(), sessionId.toString()));
    }
}
