package com.fuzentrix.backend.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiProviderResult;
import com.fuzentrix.backend.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
@Slf4j
public class GeminiChatProvider implements AiChatProvider {

    private final AiProperties properties;
    private final RestClient restClient;

    public GeminiChatProvider(AiProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getGemini().getBaseUrl())
                .requestFactory(buildRequestFactory())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public String providerName() {
        return "gemini";
    }

    @Override
    public AiProviderResult generate(AiChatPrompt prompt) {
        String apiKey = properties.getGemini().getApiKey();
        if (apiKey == null || apiKey.isBlank() || apiKey.contains("replace-me")) {
            throw new ServiceUnavailableException("Gemini chat is not configured");
        }

        try {
            JsonNode response = restClient.post()
                    .uri(uriBuilder -> uriBuilder.path("/interactions")
                            .queryParam("key", apiKey)
                            .build())
                    .body(buildRequest(prompt))
                    .retrieve()
                    .body(JsonNode.class);

            String content = extractContent(response);
            if (content == null || content.isBlank()) {
                throw new ServiceUnavailableException("Gemini returned an empty chat response");
            }

            return new AiProviderResult(providerName(), properties.getGemini().getModel(), content);
        } catch (RestClientException ex) {
            log.warn("Gemini chat request failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("Gemini chat is temporarily unavailable", ex);
        }
    }

    private ObjectNode buildRequest(AiChatPrompt prompt) {
        JsonNodeFactory f = JsonNodeFactory.instance;

        ObjectNode schema = AiJsonSchemas.courseChatSchema();
        ObjectNode responseFormat = f.objectNode();
        responseFormat.put("type", "text");
        responseFormat.put("mime_type", "application/json");
        responseFormat.set("schema", schema);

        ObjectNode generationConfig = f.objectNode();
        generationConfig.put("temperature", 0.2);
        generationConfig.put("thinking_level", "low");

        ObjectNode request = f.objectNode();
        request.put("model", properties.getGemini().getModel());
        request.put("system_instruction", prompt.systemInstruction());
        request.put("input", prompt.conversationInput());
        request.set("generation_config", generationConfig);
        request.set("response_format", responseFormat);
        return request;
    }

    private SimpleClientHttpRequestFactory buildRequestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getTimeoutSeconds() * 1000);
        factory.setReadTimeout(properties.getTimeoutSeconds() * 1000);
        return factory;
    }

    private String extractContent(JsonNode response) {
        JsonNode outputText = response.path("output_text");
        if (outputText.isTextual()) {
            return outputText.asText();
        }

        JsonNode interactionOutput = response.path("output");
        if (interactionOutput.isArray()) {
            StringBuilder text = new StringBuilder();
            for (JsonNode entry : interactionOutput) {
                JsonNode content = entry.path("content");
                if (content.isArray()) {
                    for (JsonNode contentItem : content) {
                        JsonNode textNode = contentItem.path("text");
                        if (textNode.isTextual()) {
                            text.append(textNode.asText());
                        }
                    }
                }
            }
            if (text.length() > 0) {
                return text.toString();
            }
        }

        JsonNode candidates = response.path("candidates");
        if (candidates.isArray() && !candidates.isEmpty()) {
            JsonNode parts = candidates.path(0).path("content").path("parts");
            if (parts.isArray()) {
                StringBuilder text = new StringBuilder();
                for (JsonNode part : parts) {
                    JsonNode textNode = part.path("text");
                    if (textNode.isTextual()) {
                        text.append(textNode.asText());
                    }
                }
                if (text.length() > 0) {
                    return text.toString();
                }
            }
        }

        return null;
    }
}
