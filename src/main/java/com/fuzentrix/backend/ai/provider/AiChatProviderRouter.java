package com.fuzentrix.backend.ai.provider;

import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiProviderResult;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import org.springframework.stereotype.Service;

@Service
public class AiChatProviderRouter {

    private final AiProperties properties;
    private final OpenAiChatProvider openAiChatProvider;
    private final GeminiChatProvider geminiChatProvider;

    public AiChatProviderRouter(
            AiProperties properties,
            OpenAiChatProvider openAiChatProvider,
            GeminiChatProvider geminiChatProvider) {
        this.properties = properties;
        this.openAiChatProvider = openAiChatProvider;
        this.geminiChatProvider = geminiChatProvider;
    }

    public AiProviderResult generate(AiChatPrompt prompt) {
        if (!properties.isEnabled()) {
            throw new ServiceUnavailableException("AI chat demo is disabled");
        }

        return switch (properties.getProvider().trim().toLowerCase()) {
            case "openai" -> openAiChatProvider.generate(prompt);
            case "gemini" -> geminiChatProvider.generate(prompt);
            default -> throw new ServiceUnavailableException("Unsupported AI provider: " + properties.getProvider());
        };
    }
}
