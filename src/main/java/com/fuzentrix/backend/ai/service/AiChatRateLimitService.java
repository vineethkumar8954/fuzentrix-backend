package com.fuzentrix.backend.ai.service;

import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AiChatRateLimitService {

    private static final String RATE_KEY_PREFIX = "lms:ai-chat:rate:";
    private static final String RATE_LIMIT_MESSAGE =
            "Too many chat requests right now. Please wait a moment before trying again.";

    private final StringRedisTemplate stringRedisTemplate;
    private final AiProperties aiProperties;

    public void enforceRateLimit(UUID userId) {
        Duration ttl = Duration.ofSeconds(Math.max(1, aiProperties.getRateLimit().getWindowSeconds()));
        String key = RATE_KEY_PREFIX + userId;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            stringRedisTemplate.expire(key, ttl);
        }
        if (count != null && count > Math.max(1, aiProperties.getRateLimit().getMaxRequestsPerWindow())) {
            throw new TooManyRequestsException(RATE_LIMIT_MESSAGE);
        }
    }
}
