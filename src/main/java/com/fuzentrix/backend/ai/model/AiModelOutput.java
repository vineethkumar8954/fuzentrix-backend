package com.fuzentrix.backend.ai.model;

public record AiModelOutput(
        AiChatScope scope,
        String answer,
        String refusalReason) {
}
