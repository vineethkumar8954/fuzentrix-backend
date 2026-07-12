package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.ai.model.AiChatTurn;
import com.fuzentrix.backend.ai.service.CourseChatService;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.student.StudentAiChatRequest;
import com.fuzentrix.backend.dto.response.student.StudentAiChatResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/student")
@Tag(name = "Student AI Chat", description = "Course-scoped AI chat for enrolled learners")
public class StudentAiChatController {

    private final CourseChatService courseChatService;

    public StudentAiChatController(CourseChatService courseChatService) {
        this.courseChatService = courseChatService;
    }

    @Operation(summary = "Chat with the course assistant",
            description = "Answers only about the active course context or general computer science and programming questions.")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/courses/{courseId}/ai-chat")
    public ResponseEntity<ApiResult<StudentAiChatResponse>> chat(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestBody @Valid StudentAiChatRequest request) {

        List<AiChatTurn> history = request.getHistory() == null
                ? List.of()
                : request.getHistory().stream()
                .map(entry -> new AiChatTurn(entry.getRole(), entry.getContent()))
                .toList();

        StudentAiChatResponse data = courseChatService.chat(
                courseId,
                currentUser.getId(),
                request.getItemId(),
                request.getMessage(),
                history);

        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("AI chat response generated")
                .build());
    }
}
