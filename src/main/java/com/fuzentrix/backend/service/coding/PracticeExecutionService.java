package com.fuzentrix.backend.service.coding;

import com.fuzentrix.backend.config.Judge0Properties;
import com.fuzentrix.backend.dto.request.student.PracticeExecuteRequest;
import com.fuzentrix.backend.dto.response.student.PracticeExecutionResponse;
import com.fuzentrix.backend.entity.CodingLanguage;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.NotFoundException;
import com.fuzentrix.backend.exception.TooManyRequestsException;
import com.fuzentrix.backend.repository.CodingLanguageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PracticeExecutionService {

    private static final String RATE_KEY_PREFIX  = "lms:exec:rate:";
    private static final String TOKEN_KEY_PREFIX = "lms:exec:token:";
    private static final String TOKEN_FIELD      = "judge0Token";
    private static final String USER_ID_FIELD    = "userId";
    private static final int    MAX_SOURCE_BYTES = 100_000;
    private static final int    MAX_STDIN_BYTES  = 20_000;
    private static final Duration RATE_TTL       = Duration.ofSeconds(60);
    private static final Duration TOKEN_TTL      = Duration.ofMinutes(5);

    private final Judge0Client              judge0Client;
    private final Judge0Properties          judge0Properties;
    private final CodingLanguageRepository  languageRepository;
    private final StringRedisTemplate       redisTemplate;

    public String submit(PracticeExecuteRequest request, UUID userId) {
        enforceRateLimit(userId);

        String sourceCode = request.getSourceCode();
        String stdin = request.getStdin() == null ? "" : request.getStdin();

        if (sourceCode.getBytes(StandardCharsets.UTF_8).length > MAX_SOURCE_BYTES) {
            throw new BadRequestException("Source code exceeds 100 KB limit");
        }
        if (stdin.getBytes(StandardCharsets.UTF_8).length > MAX_STDIN_BYTES) {
            throw new BadRequestException("Program input exceeds 20 KB limit");
        }

        CodingLanguage language = languageRepository.findByIdentifier(request.getLanguage())
                .filter(CodingLanguage::isActive)
                .orElseThrow(() -> new NotFoundException("Unsupported language: " + request.getLanguage()));

        String judge0Token = judge0Client.submitAsync(
                language.getJudge0LanguageId(),
                sourceCode,
                stdin,
                resolveTimeLimitSeconds(language),
                resolveMemoryLimitKb(language)
        );

        String executionId = UUID.randomUUID().toString();
        String executionKey = TOKEN_KEY_PREFIX + executionId;
        HashOperations<String, String, String> hashOps = redisTemplate.opsForHash();
        hashOps.putAll(executionKey, Map.of(
                TOKEN_FIELD, judge0Token,
                USER_ID_FIELD, userId.toString()
        ));
        redisTemplate.expire(executionKey, TOKEN_TTL);
        return executionId;
    }

    public PracticeExecutionResponse getResult(String executionId, UUID userId) {
        Map<Object, Object> executionData = redisTemplate.opsForHash().entries(TOKEN_KEY_PREFIX + executionId);
        if (executionData.isEmpty()) {
            throw new NotFoundException("Execution not found or expired");
        }

        String ownerUserId = (String) executionData.get(USER_ID_FIELD);
        String judge0Token = (String) executionData.get(TOKEN_FIELD);
        if (ownerUserId == null || judge0Token == null || !userId.toString().equals(ownerUserId)) {
            throw new NotFoundException("Execution not found or expired");
        }

        Judge0Client.SubmissionResult result = judge0Client.fetchResult(judge0Token);
        int statusId = result.status().id();

        if (statusId < 3) {
            return PracticeExecutionResponse.running();
        }

        return mapResult(result, statusId);
    }

    private void enforceRateLimit(UUID userId) {
        String key = RATE_KEY_PREFIX + userId;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            redisTemplate.expire(key, RATE_TTL);
        }
        if (count != null && count > judge0Properties.getPracticeExecRateLimit()) {
            throw new TooManyRequestsException("Execution rate limit exceeded — try again in a minute");
        }
    }

    private double resolveTimeLimitSeconds(CodingLanguage language) {
        if (language.getDefaultTimeLimitMs() > 0) {
            return language.getDefaultTimeLimitMs() / 1000.0;
        }
        return (double) judge0Properties.getPracticeTimeLimitSeconds();
    }

    private int resolveMemoryLimitKb(CodingLanguage language) {
        if (language.getDefaultMemoryLimitMb() > 0) {
            return language.getDefaultMemoryLimitMb() * 1024;
        }
        return judge0Properties.getPracticeMemoryLimitKb();
    }

    private PracticeExecutionResponse mapResult(Judge0Client.SubmissionResult r, int statusId) {
        String status = switch (statusId) {
            case 3  -> "ACCEPTED";
            case 4  -> "WRONG_ANSWER";
            case 5  -> "TIME_LIMIT_EXCEEDED";
            case 6  -> "COMPILE_ERROR";
            case 13 -> "INTERNAL_ERROR";
            default -> (statusId >= 7 && statusId <= 12) ? "RUNTIME_ERROR" : "INTERNAL_ERROR";
        };

        Double timeMs = null;
        if (r.time() != null && !r.time().isBlank()) {
            try {
                timeMs = Double.parseDouble(r.time()) * 1000.0;
            } catch (NumberFormatException ignored) {}
        }

        return PracticeExecutionResponse.builder()
                .status(status)
                .stdout(r.stdout())
                .stderr(r.stderr())
                .compileOutput(statusId == 6 ? r.compileOutput() : null)
                .timeMs(timeMs)
                .memoryKb(r.memory())
                .build();
    }
}
