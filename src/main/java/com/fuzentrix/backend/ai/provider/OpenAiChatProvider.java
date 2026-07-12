package com.fuzentrix.backend.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
public class OpenAiChatProvider implements AiChatProvider {

    private final AiProperties properties;
    private final RestClient restClient;

    public OpenAiChatProvider(AiProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getOpenai().getBaseUrl())
                .requestFactory(buildRequestFactory())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    public AiProviderResult generate(AiChatPrompt prompt) {
        String apiKey = properties.getOpenai().getApiKey();
        if (apiKey == null || apiKey.isBlank() || apiKey.contains("replace-me")) {
            throw new ServiceUnavailableException("OpenAI chat is not configured");
        }

        try {
            JsonNode response = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .body(buildRequest(prompt))
                    .retrieve()
                    .body(JsonNode.class);

            String content = extractContent(response);
            if (content == null || content.isBlank()) {
                throw new ServiceUnavailableException("OpenAI returned an empty chat response");
            }

            return new AiProviderResult(providerName(), properties.getOpenai().getModel(), content);
        } catch (RestClientException ex) {
            log.warn("OpenAI chat request failed: {}", ex.getMessage());
            throw new ServiceUnavailableException("OpenAI chat is temporarily unavailable", ex);
        }
    }

    private ObjectNode buildRequest(AiChatPrompt prompt) {
        JsonNodeFactory f = JsonNodeFactory.instance;

        ArrayNode messages = f.arrayNode();
        messages.add(messageNode("system", prompt.systemInstruction()));
        messages.add(messageNode("user", prompt.conversationInput()));

        ObjectNode jsonSchema = f.objectNode();
        jsonSchema.put("name", "course_chat_response");
        jsonSchema.set("schema", AiJsonSchemas.courseChatSchema());
        jsonSchema.put("strict", true);

        ObjectNode responseFormat = f.objectNode();
        responseFormat.put("type", "json_schema");
        responseFormat.set("json_schema", jsonSchema);

        ObjectNode request = f.objectNode();
        request.put("model", properties.getOpenai().getModel());
        request.set("messages", messages);
        request.set("response_format", responseFormat);
        request.put("temperature", 0.2);
        return request;
    }

    private ObjectNode messageNode(String role, String content) {
        JsonNodeFactory f = JsonNodeFactory.instance;
        ObjectNode node = f.objectNode();
        node.put("role", role);
        node.put("content", content);
        return node;
    }

    private SimpleClientHttpRequestFactory buildRequestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getTimeoutSeconds() * 1000);
        factory.setReadTimeout(properties.getTimeoutSeconds() * 1000);
        return factory;
    }

    private String extractContent(JsonNode response) {
        JsonNode contentNode = response.path("choices").path(0).path("message").path("content");
        if (contentNode.isTextual()) {
            return contentNode.asText();
        }
        if (contentNode.isArray()) {
            StringBuilder text = new StringBuilder();
            for (JsonNode item : contentNode) {
                if (item.isTextual()) {
                    text.append(item.asText());
                    continue;
                }
                JsonNode textNode = item.path("text");
                if (textNode.isTextual()) {
                    text.append(textNode.asText());
                }
            }
            return text.toString();
        }
        return null;
    }
}
