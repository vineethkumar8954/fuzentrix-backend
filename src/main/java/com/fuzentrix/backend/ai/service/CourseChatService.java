package com.fuzentrix.backend.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiChatScope;
import com.fuzentrix.backend.ai.model.AiChatSessionMessage;
import com.fuzentrix.backend.ai.model.AiChatSessionSnapshot;
import com.fuzentrix.backend.ai.model.AiChatTurn;
import com.fuzentrix.backend.ai.model.AiModelOutput;
import com.fuzentrix.backend.ai.model.AiProviderResult;
import com.fuzentrix.backend.ai.model.CourseChatContext;
import com.fuzentrix.backend.dto.response.student.StudentAiChatMessageResponse;
import com.fuzentrix.backend.ai.provider.AiChatProviderRouter;
import com.fuzentrix.backend.dto.response.student.StudentAiChatResponse;
import com.fuzentrix.backend.dto.response.student.StudentAiChatSessionResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Slf4j
public class CourseChatService {

    private static final String DEFAULT_REFUSAL =
            "I'm sorry, I can only help with this course and general computer science or programming topics.";

    private static final String DEFAULT_INSUFFICIENT_CONTEXT =
            "I can help with the course overview and current lesson, but I do not have the lecture's detailed video content yet.";

    private final AiProperties aiProperties;
    private final CourseChatContextBuilder courseChatContextBuilder;
    private final AiChatProviderRouter aiChatProviderRouter;
    private final AiChatSessionService aiChatSessionService;
    private final AiChatRateLimitService aiChatRateLimitService;
    private final ObjectMapper objectMapper;

    public CourseChatService(
            AiProperties aiProperties,
            CourseChatContextBuilder courseChatContextBuilder,
            AiChatProviderRouter aiChatProviderRouter,
            AiChatSessionService aiChatSessionService,
            AiChatRateLimitService aiChatRateLimitService,
            ObjectMapper objectMapper) {
        this.aiProperties = aiProperties;
        this.courseChatContextBuilder = courseChatContextBuilder;
        this.aiChatProviderRouter = aiChatProviderRouter;
        this.aiChatSessionService = aiChatSessionService;
        this.aiChatRateLimitService = aiChatRateLimitService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public StudentAiChatResponse chat(
            UUID courseId,
            UUID userId,
            Long itemId,
            String sessionId,
            String message) {
        long startedAt = System.currentTimeMillis();
        aiChatRateLimitService.enforceRateLimit(userId);
        CourseChatContext context = courseChatContextBuilder.build(courseId, userId, itemId);
        AiChatSessionSnapshot snapshot = aiChatSessionService.loadSession(userId, courseId, sessionId);
        List<AiChatTurn> trimmedHistory = trimHistory(snapshot.messages().stream()
                .map(AiChatSessionMessage::toTurn)
                .toList());

        AiChatPrompt prompt = new AiChatPrompt(
                buildSystemInstruction(context),
                buildConversationInput(trimmedHistory, message));

        AiProviderResult providerResult = aiChatProviderRouter.generate(prompt);
        AiModelOutput modelOutput = parseModelOutput(providerResult.content());
        AiModelOutput normalized = normalizeOutput(modelOutput);
        AiChatSessionSnapshot savedSession = saveConversation(
                userId,
                courseId,
                snapshot.sessionId(),
                snapshot.messages(),
                message,
                normalized);

        log.info("AI chat completed provider={} courseId={} itemId={} scope={} latencyMs={} usedItemContext={}",
                providerResult.provider(),
                courseId,
                itemId,
                normalized.scope(),
                System.currentTimeMillis() - startedAt,
                context.usedItemContext());

        return StudentAiChatResponse.builder()
                .answer(normalized.answer())
                .scope(normalized.scope())
                .provider(providerResult.provider())
                .model(providerResult.model())
                .usedItemContext(context.usedItemContext())
                .sessionId(savedSession.sessionId())
                .sessionExpiresAt(savedSession.expiresAt())
                .build();
    }

    @Transactional(readOnly = true)
    public StudentAiChatSessionResponse getSession(UUID courseId, UUID userId, String sessionId) {
        courseChatContextBuilder.build(courseId, userId, null);
        AiChatSessionSnapshot snapshot = aiChatSessionService.loadSession(userId, courseId, sessionId);
        return StudentAiChatSessionResponse.builder()
                .sessionId(snapshot.sessionId())
                .sessionExpiresAt(snapshot.expiresAt())
                .messages(snapshot.messages().stream()
                        .map(this::toMessageResponse)
                        .toList())
                .build();
    }

    List<AiChatTurn> trimHistory(List<AiChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }

        int maxTurns = Math.max(0, aiProperties.getMaxHistoryTurns());
        if (maxTurns == 0 || history.size() <= maxTurns) {
            return List.copyOf(history);
        }

        return List.copyOf(history.subList(history.size() - maxTurns, history.size()));
    }

    private String buildSystemInstruction(CourseChatContext context) {
        return """
                You are a restricted LMS teaching assistant for a computer science learning platform.
                You may answer only:
                1. questions about the active course context below
                2. general computer science or programming questions
                3. simple greetings or salutations

                You must refuse every other topic, including current events, politics, travel, health, shopping,
                entertainment, personal advice, or general world knowledge unrelated to the course or CS/programming.
                If the learner asks for lesson-specific video details that are not present in the context, do not guess.
                In that case, set scope to INSUFFICIENT_CONTEXT.
                For greeting-only messages, answer briefly and set scope to COURSE.

                Return JSON only with these exact keys:
                - scope
                - answer
                - refusalReason

                Scope must be one of:
                COURSE, GENERAL_CS, REFUSAL, INSUFFICIENT_CONTEXT

                Refusal behavior:
                - For non-course and non-CS questions, set scope to REFUSAL and use this answer:
                  %s
                - When context is missing for detailed video questions, set scope to INSUFFICIENT_CONTEXT and use this answer:
                  %s

                Course context:
                %s
                """.formatted(DEFAULT_REFUSAL, DEFAULT_INSUFFICIENT_CONTEXT, context.renderPromptContext());
    }

    private String buildConversationInput(List<AiChatTurn> history, String message) {
        StringBuilder input = new StringBuilder();
        if (!history.isEmpty()) {
            input.append("Recent conversation:\n");
            for (AiChatTurn turn : history) {
                input.append(turn.role()).append(": ").append(turn.content()).append('\n');
            }
            input.append('\n');
        }
        input.append("Current learner message:\n").append(message.trim());
        return input.toString();
    }

    private AiModelOutput parseModelOutput(String content) {
        try {
            JsonNode root = objectMapper.readTree(content);
            return new AiModelOutput(
                    parseScope(root.path("scope").asText(null)),
                    root.path("answer").asText(""),
                    root.path("refusalReason").asText(""));
        } catch (Exception ex) {
            log.warn("Failed to parse AI chat JSON output: {}", ex.getMessage());
            return new AiModelOutput(AiChatScope.REFUSAL, DEFAULT_REFUSAL, "Malformed model output");
        }
    }

    private AiModelOutput normalizeOutput(AiModelOutput output) {
        String answer = safeTrim(output.answer());
        String refusalReason = safeTrim(output.refusalReason());

        return switch (output.scope()) {
            case COURSE, GENERAL_CS -> {
                if (answer.isBlank()) {
                    yield new AiModelOutput(AiChatScope.REFUSAL, DEFAULT_REFUSAL, "Empty answer");
                }
                yield new AiModelOutput(output.scope(), answer, refusalReason);
            }
            case INSUFFICIENT_CONTEXT -> new AiModelOutput(
                    AiChatScope.INSUFFICIENT_CONTEXT,
                    answer.isBlank() ? DEFAULT_INSUFFICIENT_CONTEXT : answer,
                    refusalReason);
            case REFUSAL -> new AiModelOutput(
                    AiChatScope.REFUSAL,
                    answer.isBlank() ? DEFAULT_REFUSAL : answer,
                    refusalReason);
        };
    }

    private AiChatScope parseScope(String value) {
        if (value == null || value.isBlank()) {
            return AiChatScope.REFUSAL;
        }
        try {
            return AiChatScope.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return AiChatScope.REFUSAL;
        }
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private AiChatSessionSnapshot saveConversation(
            UUID userId,
            UUID courseId,
            String sessionId,
            List<AiChatSessionMessage> existingMessages,
            String userMessage,
            AiModelOutput modelOutput) {
        List<AiChatSessionMessage> updatedMessages = new ArrayList<>(existingMessages == null ? List.of() : existingMessages);
        updatedMessages.add(new AiChatSessionMessage("user", userMessage.trim(), null));
        updatedMessages.add(new AiChatSessionMessage("assistant", modelOutput.answer(), modelOutput.scope()));

        int maxStoredMessages = Math.max(2, aiProperties.getMaxHistoryTurns());
        if (updatedMessages.size() > maxStoredMessages) {
            updatedMessages = new ArrayList<>(updatedMessages.subList(updatedMessages.size() - maxStoredMessages, updatedMessages.size()));
        }

        return aiChatSessionService.saveSession(userId, courseId, sessionId, updatedMessages);
    }

    private StudentAiChatMessageResponse toMessageResponse(AiChatSessionMessage message) {
        return StudentAiChatMessageResponse.builder()
                .role(message.role())
                .content(message.content())
                .scope(message.scope())
                .build();
    }
}
