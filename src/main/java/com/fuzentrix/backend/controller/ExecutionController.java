package com.fuzentrix.backend.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.student.PracticeExecuteRequest;
import com.fuzentrix.backend.dto.response.student.LanguageResponse;
import com.fuzentrix.backend.dto.response.student.PracticeExecutionResponse;
import com.fuzentrix.backend.repository.CodingLanguageRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.coding.PracticeExecutionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/student/execute")
@RequiredArgsConstructor
@Tag(name = "Execution", description = "Practice code execution endpoints")
public class ExecutionController {

    private static final String   LANG_CACHE_KEY = "lms:lang:list";
    private static final Duration LANG_CACHE_TTL = Duration.ofHours(1);

    private final PracticeExecutionService  executionService;
    private final CodingLanguageRepository  languageRepository;
    private final StringRedisTemplate       redisTemplate;
    private final ObjectMapper              objectMapper;

    @Operation(summary = "List supported languages", description = "Returns all active coding languages. Response is cached in Redis for 1 hour.")
    @ApiResponse(responseCode = "200", description = "Language list returned")
    @GetMapping("/languages")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ApiResult<List<LanguageResponse>> languages() {
        String cached = redisTemplate.opsForValue().get(LANG_CACHE_KEY);
        if (cached != null) {
            try {
                return ApiResult.ok(objectMapper.readValue(cached, new TypeReference<>() {}));
            } catch (JsonProcessingException ignored) {}
        }

        List<LanguageResponse> list = languageRepository.findAllByActiveTrue().stream()
                .map(l -> new LanguageResponse(l.getId(), l.getName(), l.getIdentifier(), l.getFileExtension()))
                .toList();

        try {
            redisTemplate.opsForValue().set(LANG_CACHE_KEY, objectMapper.writeValueAsString(list), LANG_CACHE_TTL);
        } catch (JsonProcessingException ignored) {}

        return ApiResult.ok(list);
    }

    @Operation(summary = "Submit code for execution", description = "Submits code to the Judge0 execution engine. Returns an executionId to poll for results.")
    @ApiResponses({
        @ApiResponse(responseCode = "202", description = "Execution accepted — poll /{executionId} for results"),
        @ApiResponse(responseCode = "400", description = "Validation error or unsupported language")
    })
    @PostMapping("/run")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<ApiResult<Map<String, String>>> run(
            @Valid @RequestBody PracticeExecuteRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        String executionId = executionService.submit(request, userDetails.getId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResult.ok(Map.of("executionId", executionId)));
    }

    @Operation(summary = "Get execution result", description = "Polls for the result of a previously submitted code execution. Returns PENDING until the judge responds.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Result returned (may be PENDING)"),
        @ApiResponse(responseCode = "404", description = "Execution ID not found or expired")
    })
    @GetMapping("/{executionId}")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ApiResult<PracticeExecutionResponse> getResult(
            @PathVariable String executionId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ApiResult.ok(executionService.getResult(executionId, userDetails.getId()));
    }
}
