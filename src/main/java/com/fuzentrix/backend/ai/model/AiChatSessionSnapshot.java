package com.fuzentrix.backend.ai.model;

import java.time.OffsetDateTime;
import java.util.List;

public record AiChatSessionSnapshot(
        String sessionId,
        OffsetDateTime expiresAt,
        List<AiChatSessionMessage> messages) {
}
