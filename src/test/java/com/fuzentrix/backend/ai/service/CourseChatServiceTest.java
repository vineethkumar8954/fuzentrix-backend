package com.fuzentrix.backend.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.ai.config.AiProperties;
import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiChatScope;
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

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseChatServiceTest {

    @Mock
    private CourseChatContextBuilder contextBuilder;

    @Mock
    private AiChatProviderRouter providerRouter;

    private CourseChatService service;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.setMaxHistoryTurns(6);
        service = new CourseChatService(properties, contextBuilder, providerRouter, new ObjectMapper());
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

        when(contextBuilder.build(courseId, userId, null))
                .thenReturn(new CourseChatContext("Course title: Algorithms", false));
        when(providerRouter.generate(any(AiChatPrompt.class)))
                .thenReturn(new AiProviderResult("openai", "gpt-5.4-mini", "not-json"));

        StudentAiChatResponse response = service.chat(
                courseId,
                userId,
                null,
                "hello",
                List.of());

        assertEquals(AiChatScope.REFUSAL, response.getScope());
        assertEquals("openai", response.getProvider());
        assertTrue(response.getAnswer().contains("I can only help with this course"));
    }

    @Test
    void chatBuildsPromptWithTrimmedHistory() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(contextBuilder.build(courseId, userId, 42L))
                .thenReturn(new CourseChatContext("Course title: Java", true));
        when(providerRouter.generate(any(AiChatPrompt.class)))
                .thenReturn(new AiProviderResult("gemini", "gemini-2.5-flash-lite",
                        "{\"scope\":\"GENERAL_CS\",\"answer\":\"Use a loop.\",\"refusalReason\":\"\"}"));

        service.chat(courseId, userId, 42L, "How do loops work?", List.of(
                new AiChatTurn("user", "1"),
                new AiChatTurn("assistant", "2"),
                new AiChatTurn("user", "3"),
                new AiChatTurn("assistant", "4"),
                new AiChatTurn("user", "5"),
                new AiChatTurn("assistant", "6"),
                new AiChatTurn("user", "7")
        ));

        ArgumentCaptor<AiChatPrompt> promptCaptor = ArgumentCaptor.forClass(AiChatPrompt.class);
        verify(providerRouter).generate(promptCaptor.capture());
        String conversationInput = promptCaptor.getValue().conversationInput();
        assertTrue(conversationInput.contains("assistant: 6"));
        assertTrue(conversationInput.contains("user: 7"));
        assertTrue(!conversationInput.contains("user: 1"));
    }
}
