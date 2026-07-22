package com.fuzentrix.backend.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.judge0")
@Getter
@Setter
public class Judge0Properties {
    private String baseUrl = "http://localhost:2358";
    private String authToken = "";
    private int connectTimeoutSeconds = 5;
    private int readTimeoutSeconds = 30;
    private int practiceTimeLimitSeconds = 5;
    private int practiceMemoryLimitKb = 131072;
    private int practiceExecRateLimit = 10;
}
