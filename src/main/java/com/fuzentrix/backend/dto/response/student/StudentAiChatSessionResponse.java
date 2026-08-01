package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.List;

@Getter
@Setter
@Builder
public class StudentAiChatSessionResponse {
    private String sessionId;
    private OffsetDateTime sessionExpiresAt;
    private List<StudentAiChatMessageResponse> messages;
}
