package com.fuzentrix.backend.dto.request.student;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class StudentAiChatRequest {

    @NotBlank(message = "message is required")
    @Size(max = 2000, message = "message must be at most 2000 characters")
    private String message;

    private Long itemId;

    @Valid
    private List<HistoryMessage> history = new ArrayList<>();

    @Getter
    @Setter
    public static class HistoryMessage {

        @NotBlank(message = "role is required")
        @Pattern(regexp = "user|assistant", message = "role must be user or assistant")
        private String role;

        @NotBlank(message = "content is required")
        @Size(max = 2000, message = "content must be at most 2000 characters")
        private String content;
    }
}
