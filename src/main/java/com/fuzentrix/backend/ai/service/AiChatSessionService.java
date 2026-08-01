package com.fuzentrix.backend.ai.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatSessionMessage;
import com.fuzentrix.backend.ai.model.AiChatSessionSnapshot;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiChatSessionService {

    private static final String SESSION_KEY_PREFIX = "lms:ai-chat:session:";
    private static final TypeReference<List<AiChatSessionMessage>> MESSAGE_LIST_TYPE = new TypeReference<>() { };

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;

    public AiChatSessionSnapshot loadSession(UUID userId, UUID courseId, String requestedSessionId) {
        String sessionId = resolveSessionId(requestedSessionId);
        String key = buildKey(userId, courseId, sessionId);
        String payload = stringRedisTemplate.opsForValue().get(key);
        List<AiChatSessionMessage> messages = deserializeMessages(payload);

        Long ttlSeconds = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
        long effectiveTtlSeconds = ttlSeconds != null && ttlSeconds > 0
                ? ttlSeconds
                : aiProperties.getSessionTtlSeconds();

        return new AiChatSessionSnapshot(
                sessionId,
                OffsetDateTime.now().plusSeconds(Math.max(1, effectiveTtlSeconds)),
                messages);
    }

    public AiChatSessionSnapshot saveSession(
            UUID userId,
            UUID courseId,
            String requestedSessionId,
            List<AiChatSessionMessage> messages) {
        String sessionId = resolveSessionId(requestedSessionId);
        String key = buildKey(userId, courseId, sessionId);
        List<AiChatSessionMessage> sanitizedMessages = messages == null ? List.of() : List.copyOf(messages);

        try {
            stringRedisTemplate.opsForValue().set(
                    key,
                    objectMapper.writeValueAsString(sanitizedMessages),
                    aiProperties.getSessionTtlSeconds(),
                    TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.warn("Failed to persist AI chat session userId={} courseId={} sessionId={} reason={}",
                    userId, courseId, sessionId, ex.getMessage());
        }

        return new AiChatSessionSnapshot(
                sessionId,
                OffsetDateTime.now().plusSeconds(Math.max(1, aiProperties.getSessionTtlSeconds())),
                sanitizedMessages);
    }

    private List<AiChatSessionMessage> deserializeMessages(String payload) {
        if (payload == null || payload.isBlank()) {
            return List.of();
        }
        try {
            List<AiChatSessionMessage> messages = objectMapper.readValue(payload, MESSAGE_LIST_TYPE);
            return messages == null ? List.of() : List.copyOf(messages);
        } catch (Exception ex) {
            log.warn("Failed to deserialize AI chat session payload: {}", ex.getMessage());
            return List.of();
        }
    }

    private String resolveSessionId(String requestedSessionId) {
        if (requestedSessionId == null || requestedSessionId.isBlank()) {
            return UUID.randomUUID().toString();
        }
        return requestedSessionId.trim();
    }

    private String buildKey(UUID userId, UUID courseId, String sessionId) {
        return SESSION_KEY_PREFIX + userId + ":" + courseId + ":" + sessionId;
    }
}
