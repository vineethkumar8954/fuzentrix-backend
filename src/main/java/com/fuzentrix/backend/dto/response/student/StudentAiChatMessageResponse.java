package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.ai.model.AiChatScope;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class StudentAiChatMessageResponse {
    private String role;
    private String content;
    private AiChatScope scope;
}
