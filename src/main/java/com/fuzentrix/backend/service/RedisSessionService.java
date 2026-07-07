package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.repository.UserSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class RedisSessionService {

    private final StringRedisTemplate stringRedisTemplate;
    private final UserSessionRepository userSessionRepository;

    private static final String ACTIVE_SESSION_KEY_PREFIX = "active-session:";

    /**
     * Saves the active session ID in Redis for a specific user with a defined TTL.
     */
    public void saveActiveSession(String userId, String sessionId, long ttlMs) {
        stringRedisTemplate.opsForValue().set(
                ACTIVE_SESSION_KEY_PREFIX + userId,
                sessionId,
                ttlMs,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * Retrieves the active session ID for a specific user from Redis.
     */
    public String getActiveSession(String userId) {
        return stringRedisTemplate.opsForValue().get(ACTIVE_SESSION_KEY_PREFIX + userId);
    }

    /**
     * Checks whether the provided session is still the active one for this user.
     * Falls back to PostgreSQL on Redis cache misses and repopulates Redis when possible.
     */
    public boolean isSessionActive(String userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return false;
        }

        String activeSessionId = getActiveSession(userId);
        if (activeSessionId != null) {
            return activeSessionId.equals(sessionId);
        }

        try {
            UUID userUuid = UUID.fromString(userId);
            UUID sessionUuid = UUID.fromString(sessionId);
            OffsetDateTime now = OffsetDateTime.now();
            Optional<UserSession> session = userSessionRepository.findActiveSessionByIdAndUserId(
                    sessionUuid,
                    userUuid,
                    now
            );

            if (session.isEmpty()) {
                return false;
            }

            long ttlMs = Duration.between(now, session.get().getExpiresAt()).toMillis();
            if (ttlMs > 0) {
                saveActiveSession(userId, sessionId, ttlMs);
            }
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Removes the active session key from Redis for a specific user.
     */
    public void deleteActiveSession(String userId) {
        stringRedisTemplate.delete(ACTIVE_SESSION_KEY_PREFIX + userId);
    }
}
