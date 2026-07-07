package com.fuzentrix.backend.service.coding;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.config.Judge0Properties;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

@Component
@Slf4j
public class Judge0Client {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public Judge0Client(Judge0Properties props, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(props.getConnectTimeoutSeconds()).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(props.getReadTimeoutSeconds()).toMillis());

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(factory);

        if (props.getAuthToken() != null && !props.getAuthToken().isBlank()) {
            builder.defaultHeader("X-Auth-Token", props.getAuthToken());
        }

        this.restClient = builder.build();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenResponse(
            @JsonProperty("token") String token
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Status(
            @JsonProperty("id") int id,
            @JsonProperty("description") String description
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SubmissionResult(
            @JsonProperty("token") String token,
            @JsonProperty("status") Status status,
            @JsonProperty("stdout") String stdout,
            @JsonProperty("stderr") String stderr,
            @JsonProperty("compile_output") String compileOutput,
            @JsonProperty("time") String time,
            @JsonProperty("memory") Integer memory
    ) {}

    public String submitAsync(int languageId, String sourceCode, String stdin,
                              double cpuTimeLimitSeconds, int memoryLimitKb) {
        String encodedSource = Base64.getEncoder().encodeToString(
                (sourceCode == null ? "" : sourceCode).getBytes(StandardCharsets.UTF_8));
        String encodedStdin = Base64.getEncoder().encodeToString(
                (stdin == null ? "" : stdin).getBytes(StandardCharsets.UTF_8));

        String body;
        try {
            body = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                    .put("language_id",     languageId)
                    .put("source_code",     encodedSource)
                    .put("stdin",           encodedStdin)
                    .put("cpu_time_limit",  cpuTimeLimitSeconds)
                    .put("memory_limit",    memoryLimitKb)
                    .put("enable_per_process_and_thread_time_limit", true)
                    .put("enable_per_process_and_thread_memory_limit", true));
        } catch (JsonProcessingException e) {
            throw new ServiceUnavailableException("Failed to build submission request");
        }

        try {
            TokenResponse response = restClient.post()
                    .uri("/submissions?base64_encoded=true")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(TokenResponse.class);
            if (response == null || response.token() == null) {
                throw new ServiceUnavailableException("Code execution service returned no token");
            }
            return response.token();
        } catch (RestClientException e) {
            log.error("Judge0 submit failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Code execution service is unavailable");
        }
    }

    public SubmissionResult fetchResult(String token) {
        try {
            SubmissionResult result = restClient.get()
                    .uri("/submissions/{token}?base64_encoded=true", token)
                    .retrieve()
                    .body(SubmissionResult.class);
            if (result == null) {
                throw new ServiceUnavailableException("Code execution service returned no result");
            }
            if (result.status() == null) {
                throw new ServiceUnavailableException("Code execution service returned no status");
            }
            return decodeResult(result);
        } catch (RestClientException e) {
            log.error("Judge0 fetch failed for token {}: {}", token, e.getMessage());
            throw new ServiceUnavailableException("Code execution service is unavailable");
        }
    }

    private SubmissionResult decodeResult(SubmissionResult r) {
        return new SubmissionResult(
                r.token(), r.status(),
                decodeField(r.stdout()),
                decodeField(r.stderr()),
                decodeField(r.compileOutput()),
                r.time(), r.memory()
        );
    }

    private String decodeField(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return new String(Base64.getMimeDecoder().decode(value.trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }
}
