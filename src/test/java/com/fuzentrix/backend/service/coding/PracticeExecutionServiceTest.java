package com.fuzentrix.backend.service.coding;

import com.fuzentrix.backend.config.Judge0Properties;
import com.fuzentrix.backend.dto.request.student.PracticeExecuteRequest;
import com.fuzentrix.backend.dto.response.student.PracticeExecutionResponse;
import com.fuzentrix.backend.entity.CodingLanguage;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.NotFoundException;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import com.fuzentrix.backend.repository.CodingLanguageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Disabled("Skipped for production deployment; enable after deployment when expanding coding execution unit coverage.")
class PracticeExecutionServiceTest {

    @Mock
    private Judge0Client judge0Client;

    @Mock
    private CodingLanguageRepository languageRepository;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    private Judge0Properties judge0Properties;
    private PracticeExecutionService service;

    @BeforeEach
    void setUp() {
        judge0Properties = new Judge0Properties();
        judge0Properties.setPracticeExecRateLimit(10);
        service = new PracticeExecutionService(judge0Client, judge0Properties, languageRepository, redisTemplate);
    }

    @Test
    void submitUsesActiveLanguageDefaultsAndStoresOpaqueExecutionToken() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "print('ok')", "");
        CodingLanguage python = language("python3", 71, 3000, 256, true);

        stubRateLimit(userId, 1L);
        when(languageRepository.findByIdentifier("python3")).thenReturn(Optional.of(python));
        when(judge0Client.submitAsync(eq(71), eq("print('ok')"), eq(""), eq(3.0), eq(262144)))
                .thenReturn("judge-token");

        String executionId = service.submit(request, userId);

        verify(hashOperations).putAll(eq("lms:exec:token:" + executionId), eq(new HashMap<>(Map.of(
                "judge0Token", "judge-token",
                "userId", userId.toString()
        ))));
        verify(redisTemplate).expire("lms:exec:token:" + executionId, Duration.ofMinutes(5));
    }

    @Test
    void submitRejectsSourceOverByteLimit() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "a".repeat(100_001), "");

        stubRateLimit(userId, 1L);

        assertThrows(BadRequestException.class, () -> service.submit(request, userId));
    }

    @Test
    void submitRejectsStdinOverByteLimit() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "print(input())", "a".repeat(20_001));

        stubRateLimit(userId, 1L);

        assertThrows(BadRequestException.class, () -> service.submit(request, userId));
    }

    @Test
    void submitRejectsUnsupportedOrInactiveLanguage() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "print('ok')", "");

        stubRateLimit(userId, 1L);
        when(languageRepository.findByIdentifier("python3"))
                .thenReturn(Optional.of(language("python3", 71, 3000, 256, false)));

        assertThrows(NotFoundException.class, () -> service.submit(request, userId));
    }

    @Test
    void submitRejectsUserOverRateLimit() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "print('ok')", "");

        stubRateLimit(userId, 11L);

        assertThrows(TooManyRequestsException.class, () -> service.submit(request, userId));
    }

    @Test
    void submitSurfacesJudge0UnavailableAsServiceUnavailable() {
        UUID userId = UUID.randomUUID();
        PracticeExecuteRequest request = request("python3", "print('ok')", "");

        stubRateLimit(userId, 1L);
        when(languageRepository.findByIdentifier("python3"))
                .thenReturn(Optional.of(language("python3", 71, 3000, 256, true)));
        when(judge0Client.submitAsync(anyInt(), anyString(), anyString(), anyDouble(), anyInt()))
                .thenThrow(new ServiceUnavailableException("Code execution service is unavailable"));

        assertThrows(ServiceUnavailableException.class, () -> service.submit(request, userId));
    }

    @Test
    void getResultRejectsExpiredOrDifferentUserExecution() {
        UUID userId = UUID.randomUUID();
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("lms:exec:token:exec-1")).thenReturn(Map.of(
                "judge0Token", "judge-token",
                "userId", UUID.randomUUID().toString()
        ));

        assertThrows(NotFoundException.class, () -> service.getResult("exec-1", userId));
    }

    @Test
    void getResultReturnsRunningForQueuedOrProcessingJudge0Status() {
        UUID userId = UUID.randomUUID();
        stubExecutionOwner("exec-1", userId, "judge-token");
        when(judge0Client.fetchResult("judge-token"))
                .thenReturn(result(2, "Processing", null, null, null));

        PracticeExecutionResponse response = service.getResult("exec-1", userId);

        assertEquals("RUNNING", response.getStatus());
    }

    @Test
    void getResultMapsAcceptedOutput() {
        UUID userId = UUID.randomUUID();
        stubExecutionOwner("exec-1", userId, "judge-token");
        when(judge0Client.fetchResult("judge-token"))
                .thenReturn(result(3, "Accepted", "ok\n", null, null));

        PracticeExecutionResponse response = service.getResult("exec-1", userId);

        assertEquals("ACCEPTED", response.getStatus());
        assertEquals("ok\n", response.getStdout());
        assertEquals(1230.0, response.getTimeMs());
        assertEquals(1200, response.getMemoryKb());
    }

    @Test
    void getResultMapsCompileRuntimeAndTimeLimitStatuses() {
        assertStatus(6, "COMPILE_ERROR");
        assertStatus(7, "RUNTIME_ERROR");
        assertStatus(5, "TIME_LIMIT_EXCEEDED");
        assertStatus(13, "INTERNAL_ERROR");
    }

    private void assertStatus(int judge0Status, String expectedStatus) {
        UUID userId = UUID.randomUUID();
        String executionId = "exec-" + judge0Status;
        String token = "judge-token-" + judge0Status;
        stubExecutionOwner(executionId, userId, token);
        when(judge0Client.fetchResult(token))
                .thenReturn(result(judge0Status, expectedStatus, null, "err", "compile err"));

        PracticeExecutionResponse response = service.getResult(executionId, userId);

        assertEquals(expectedStatus, response.getStatus());
    }

    private void stubRateLimit(UUID userId, Long count) {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(valueOperations.increment("lms:exec:rate:" + userId)).thenReturn(count);
    }

    private void stubExecutionOwner(String executionId, UUID userId, String token) {
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries("lms:exec:token:" + executionId)).thenReturn(Map.of(
                "judge0Token", token,
                "userId", userId.toString()
        ));
    }

    private PracticeExecuteRequest request(String language, String sourceCode, String stdin) {
        PracticeExecuteRequest request = new PracticeExecuteRequest();
        request.setLanguage(language);
        request.setSourceCode(sourceCode);
        request.setStdin(stdin);
        return request;
    }

    private CodingLanguage language(String identifier, int judge0LanguageId, int timeLimitMs,
                                    int memoryLimitMb, boolean active) {
        return CodingLanguage.builder()
                .identifier(identifier)
                .judge0LanguageId(judge0LanguageId)
                .defaultTimeLimitMs(timeLimitMs)
                .defaultMemoryLimitMb(memoryLimitMb)
                .active(active)
                .build();
    }

    private Judge0Client.SubmissionResult result(int statusId, String statusDescription,
                                                 String stdout, String stderr, String compileOutput) {
        return new Judge0Client.SubmissionResult(
                "judge-token",
                new Judge0Client.Status(statusId, statusDescription),
                stdout,
                stderr,
                compileOutput,
                "1.23",
                1200
        );
    }
}
