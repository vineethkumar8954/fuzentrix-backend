package com.fuzentrix.backend.ai.model;

public record AiChatSessionMessage(
        String role,
        String content,
        AiChatScope scope) {

    public AiChatTurn toTurn() {
        return new AiChatTurn(role, content);
    }
}
