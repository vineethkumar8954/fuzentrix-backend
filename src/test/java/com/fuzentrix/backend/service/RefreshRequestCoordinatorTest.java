package com.fuzentrix.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshRequestCoordinatorTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private final Map<String, String> redisValues = new ConcurrentHashMap<>();
    private RefreshRequestCoordinator coordinator;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        org.mockito.Mockito.lenient().when(valueOperations.get(any())).thenAnswer(invocation ->
                redisValues.get(invocation.getArgument(0, String.class)));
        org.mockito.Mockito.lenient().when(
                valueOperations.setIfAbsent(any(), any(), any(Duration.class))).thenAnswer(invocation ->
                redisValues.putIfAbsent(
                        invocation.getArgument(0, String.class),
                        invocation.getArgument(1, String.class)
                ) == null);
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            redisValues.put(
                    invocation.getArgument(0, String.class),
                    invocation.getArgument(1, String.class)
            );
            return null;
        }).when(valueOperations).set(any(), any(), any(Duration.class));

        coordinator = new RefreshRequestCoordinator(redisTemplate, new ObjectMapper());
        ReflectionTestUtils.setField(coordinator, "lockTtlSeconds", 10L);
        ReflectionTestUtils.setField(coordinator, "resultTtlSeconds", 15L);
        ReflectionTestUtils.setField(coordinator, "waitTimeoutMs", 2_000L);
        ReflectionTestUtils.setField(coordinator, "pollIntervalMs", 5L);
    }

    @Test
    void concurrentRequestsReceiveSameRotationResult() throws Exception {
        String tokenHash = "submitted-token-hash";
        RefreshTokenPair expected = new RefreshTokenPair("same-access", "same-refresh");
        AtomicInteger rotations = new AtomicInteger();
        CountDownLatch rotationStarted = new CountDownLatch(1);
        CountDownLatch allowRotation = new CountDownLatch(1);

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> coordinator.coordinate(tokenHash, () -> {
                rotations.incrementAndGet();
                rotationStarted.countDown();
                try {
                    assertTrue(allowRotation.await(1, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return expected;
            }));
            assertTrue(rotationStarted.await(1, TimeUnit.SECONDS));
            var second = executor.submit(() -> coordinator.coordinate(tokenHash, () -> {
                rotations.incrementAndGet();
                return new RefreshTokenPair("wrong-access", "wrong-refresh");
            }));

            allowRotation.countDown();

            assertEquals(expected, first.get(2, TimeUnit.SECONDS));
            assertEquals(expected, second.get(2, TimeUnit.SECONDS));
            assertEquals(1, rotations.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void redisFailureDoesNotInvokeRotation() {
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("down"))
                .when(valueOperations).get(any());
        AtomicInteger rotations = new AtomicInteger();

        assertThrows(ServiceUnavailableException.class, () ->
                coordinator.coordinate("hash", () -> {
                    rotations.incrementAndGet();
                    return new RefreshTokenPair("access", "refresh");
                }));

        assertEquals(0, rotations.get());
    }

    @Test
    void lockTimeoutDoesNotInvokeRotation() {
        org.mockito.Mockito.doReturn(null).when(valueOperations).get(any());
        org.mockito.Mockito.doReturn(false).when(valueOperations)
                .setIfAbsent(any(), any(), any(Duration.class));
        ReflectionTestUtils.setField(coordinator, "waitTimeoutMs", 10L);
        ReflectionTestUtils.setField(coordinator, "pollIntervalMs", 1L);
        AtomicInteger rotations = new AtomicInteger();

        assertThrows(ServiceUnavailableException.class, () ->
                coordinator.coordinate("hash", () -> {
                    rotations.incrementAndGet();
                    return new RefreshTokenPair("access", "refresh");
                }));

        assertEquals(0, rotations.get());
    }
}
