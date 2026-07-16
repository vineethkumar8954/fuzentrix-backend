package com.fuzentrix.backend.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.ai")
@Getter
@Setter
public class AiProperties {

    private boolean enabled = true;
    private String provider = "openai";
    private int timeoutSeconds = 20;
    private int maxHistoryTurns = 6;
    private long sessionTtlSeconds = 7200;
    private RateLimit rateLimit = new RateLimit();
    private OpenAi openai = new OpenAi();
    private Gemini gemini = new Gemini();

    @Getter
    @Setter
    public static class RateLimit {
        private int maxRequestsPerWindow = 20;
        private int windowSeconds = 60;
    }

    @Getter
    @Setter
    public static class OpenAi {
        private String apiKey = "";
        private String baseUrl = "https://api.openai.com/v1";
        private String model = "gpt-5.4-mini";
    }

    @Getter
    @Setter
    public static class Gemini {
        private String apiKey = "";
        private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
        private String model = "gemini-2.5-flash-lite";
    }
}
