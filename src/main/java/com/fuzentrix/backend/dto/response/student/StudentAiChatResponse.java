package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.ai.model.AiChatScope;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
public class StudentAiChatResponse {
    private String answer;
    private AiChatScope scope;
    private String provider;
    private String model;
    private boolean usedItemContext;
    private String sessionId;
    private OffsetDateTime sessionExpiresAt;
}
