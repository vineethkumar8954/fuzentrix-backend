package com.fuzentrix.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshRequestCoordinator {

    private static final String LOCK_KEY_PREFIX = "lms:refresh:lock:";
    private static final String RESULT_KEY_PREFIX = "lms:refresh:result:";
    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>(
            """
                    if redis.call('get', KEYS[1]) == ARGV[1] then
                        return redis.call('del', KEYS[1])
                    end
                    return 0
                    """,
            Long.class
    );

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.session.refresh-coordination.lock-ttl-seconds:10}")
    private long lockTtlSeconds;

    @Value("${app.session.refresh-coordination.result-ttl-seconds:15}")
    private long resultTtlSeconds;

    @Value("${app.session.refresh-coordination.wait-timeout-ms:5000}")
    private long waitTimeoutMs;

    @Value("${app.session.refresh-coordination.poll-interval-ms:50}")
    private long pollIntervalMs;

    public RefreshTokenPair coordinate(
            String submittedTokenHash,
            Supplier<RefreshTokenPair> rotation
    ) {
        RefreshTokenPair cached = readCachedResult(submittedTokenHash);
        if (cached != null) {
            return cached;
        }

        String lockKey = LOCK_KEY_PREFIX + submittedTokenHash;
        String lockOwner = UUID.randomUUID().toString();
        long deadline = System.currentTimeMillis() + waitTimeoutMs;

        while (System.currentTimeMillis() <= deadline) {
            if (tryAcquire(lockKey, lockOwner)) {
                try {
                    RefreshTokenPair resultAfterLock = readCachedResult(submittedTokenHash);
                    if (resultAfterLock != null) {
                        return resultAfterLock;
                    }

                    RefreshTokenPair rotated = rotation.get();
                    cacheResultBestEffort(submittedTokenHash, rotated);
                    return rotated;
                } finally {
                    releaseBestEffort(lockKey, lockOwner);
                }
            }

            RefreshTokenPair resultWhileWaiting = readCachedResult(submittedTokenHash);
            if (resultWhileWaiting != null) {
                return resultWhileWaiting;
            }
            pauseBeforeRetry();
        }

        throw new ServiceUnavailableException("REFRESH_IN_PROGRESS");
    }

    private boolean tryAcquire(String lockKey, String lockOwner) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(
                    lockKey,
                    lockOwner,
                    Duration.ofSeconds(lockTtlSeconds)
            ));
        } catch (DataAccessException ex) {
            throw new ServiceUnavailableException("REFRESH_IN_PROGRESS", ex);
        }
    }

    private RefreshTokenPair readCachedResult(String submittedTokenHash) {
        String resultKey = RESULT_KEY_PREFIX + submittedTokenHash;
        try {
            String serialized = stringRedisTemplate.opsForValue().get(resultKey);
            if (serialized == null) {
                return null;
            }
            try {
                return objectMapper.readValue(serialized, RefreshTokenPair.class);
            } catch (JsonProcessingException ex) {
                stringRedisTemplate.delete(resultKey);
                log.warn("Discarded malformed refresh idempotency result");
                return null;
            }
        } catch (DataAccessException ex) {
            throw new ServiceUnavailableException("REFRESH_IN_PROGRESS", ex);
        }
    }

    private void cacheResultBestEffort(String submittedTokenHash, RefreshTokenPair result) {
        try {
            String serialized = objectMapper.writeValueAsString(result);
            stringRedisTemplate.opsForValue().set(
                    RESULT_KEY_PREFIX + submittedTokenHash,
                    serialized,
                    Duration.ofSeconds(resultTtlSeconds)
            );
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize refresh result", ex);
        } catch (DataAccessException ex) {
            // The first request must still receive its successfully committed rotation.
            log.warn("Unable to cache refresh idempotency result; duplicate refreshes may need to retry", ex);
        }
    }

    private void releaseBestEffort(String lockKey, String lockOwner) {
        try {
            stringRedisTemplate.execute(RELEASE_LOCK_SCRIPT, List.of(lockKey), lockOwner);
        } catch (DataAccessException ex) {
            log.warn("Unable to release refresh coordination lock; TTL will release it", ex);
        }
    }

    private void pauseBeforeRetry() {
        try {
            Thread.sleep(Math.max(1, pollIntervalMs));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("REFRESH_IN_PROGRESS", ex);
        }
    }
}
