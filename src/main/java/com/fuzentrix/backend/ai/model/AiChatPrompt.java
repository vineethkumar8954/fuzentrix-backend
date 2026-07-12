package com.fuzentrix.backend.ai.model;

public record AiChatPrompt(
        String systemInstruction,
        String conversationInput) {
}
