package com.fuzentrix.backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class RedisSessionService {

    private final StringRedisTemplate stringRedisTemplate;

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
     * Removes the active session key from Redis for a specific user.
     */
    public void deleteActiveSession(String userId) {
        stringRedisTemplate.delete(ACTIVE_SESSION_KEY_PREFIX + userId);
    }
}
