package com.fuzentrix.backend.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiChatScope;
import com.fuzentrix.backend.ai.model.AiChatSessionMessage;
import com.fuzentrix.backend.ai.model.AiChatSessionSnapshot;
import com.fuzentrix.backend.ai.model.AiChatTurn;
import com.fuzentrix.backend.ai.model.AiProviderResult;
import com.fuzentrix.backend.ai.model.CourseChatContext;
import com.fuzentrix.backend.ai.provider.AiChatProviderRouter;
import com.fuzentrix.backend.dto.response.student.StudentAiChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseChatServiceTest {

    @Mock
    private CourseChatContextBuilder contextBuilder;

    @Mock
    private AiChatProviderRouter providerRouter;

    @Mock
    private AiChatSessionService sessionService;

    @Mock
    private AiChatRateLimitService rateLimitService;

    private CourseChatService service;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.setMaxHistoryTurns(6);
        service = new CourseChatService(
                properties,
                contextBuilder,
                providerRouter,
                sessionService,
                rateLimitService,
                new ObjectMapper());
    }

    @Test
    void trimHistoryKeepsOnlyLastSixTurns() {
        List<AiChatTurn> trimmed = service.trimHistory(List.of(
                new AiChatTurn("user", "1"),
                new AiChatTurn("assistant", "2"),
                new AiChatTurn("user", "3"),
                new AiChatTurn("assistant", "4"),
                new AiChatTurn("user", "5"),
                new AiChatTurn("assistant", "6"),
                new AiChatTurn("user", "7"),
                new AiChatTurn("assistant", "8")
        ));

        assertEquals(6, trimmed.size());
        assertEquals("3", trimmed.get(0).content());
        assertEquals("8", trimmed.get(5).content());
    }

    @Test
    void chatFallsBackToSafeRefusalWhenProviderReturnsMalformedJson() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String sessionId = "session-1";

        when(contextBuilder.build(courseId, userId, null))
                .thenReturn(courseContext("Algorithms", false));
        when(sessionService.loadSession(userId, courseId, sessionId))
                .thenReturn(snapshot(sessionId, List.of()));
        when(providerRouter.generate(any(AiChatPrompt.class)))
                .thenReturn(new AiProviderResult("openai", "gpt-5.4-mini", "not-json"));
        when(sessionService.saveSession(eq(userId), eq(courseId), eq(sessionId), anyList()))
                .thenAnswer(invocation -> snapshot(sessionId, invocation.getArgument(3)));

        StudentAiChatResponse response = service.chat(
                courseId,
                userId,
                null,
                sessionId,
                "hello");

        assertEquals(AiChatScope.REFUSAL, response.getScope());
        assertEquals("openai", response.getProvider());
        assertTrue(response.getAnswer().contains("I can only help with this course"));
    }

    @Test
    void chatBuildsPromptWithTrimmedHistory() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String sessionId = "session-2";

        when(contextBuilder.build(courseId, userId, 42L))
                .thenReturn(courseContext("Java", true));
        when(sessionService.loadSession(userId, courseId, sessionId))
                .thenReturn(snapshot(sessionId, List.of(
                        new AiChatSessionMessage("user", "1", null),
                        new AiChatSessionMessage("assistant", "2", AiChatScope.COURSE),
                        new AiChatSessionMessage("user", "3", null),
                        new AiChatSessionMessage("assistant", "4", AiChatScope.COURSE),
                        new AiChatSessionMessage("user", "5", null),
                        new AiChatSessionMessage("assistant", "6", AiChatScope.COURSE),
                        new AiChatSessionMessage("user", "7", null))));
        when(providerRouter.generate(any(AiChatPrompt.class)))
                .thenReturn(new AiProviderResult("gemini", "gemini-2.5-flash-lite",
                        "{\"scope\":\"GENERAL_CS\",\"answer\":\"Use a loop.\",\"refusalReason\":\"\"}"));
        when(sessionService.saveSession(eq(userId), eq(courseId), eq(sessionId), anyList()))
                .thenAnswer(invocation -> snapshot(sessionId, invocation.getArgument(3)));

        service.chat(courseId, userId, 42L, sessionId, "How do loops work?");

        ArgumentCaptor<AiChatPrompt> promptCaptor = ArgumentCaptor.forClass(AiChatPrompt.class);
        verify(providerRouter).generate(promptCaptor.capture());
        String conversationInput = promptCaptor.getValue().conversationInput();
        assertTrue(conversationInput.contains("assistant: 6"));
        assertTrue(conversationInput.contains("user: 7"));
        assertFalse(conversationInput.contains("user: 1"));
    }

    private CourseChatContext courseContext(String title, boolean usedItemContext) {
        return new CourseChatContext(title, "Course description", List.of("Introduction"), null, usedItemContext);
    }

    private AiChatSessionSnapshot snapshot(String sessionId, List<AiChatSessionMessage> messages) {
        return new AiChatSessionSnapshot(sessionId, OffsetDateTime.now().plusMinutes(15), messages);
    }
}
