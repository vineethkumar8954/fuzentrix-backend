package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CreateQuestionRequest;
import com.fuzentrix.backend.dto.request.ReorderQuestionsRequest;
import com.fuzentrix.backend.dto.request.UpdateQuestionRequest;
import com.fuzentrix.backend.dto.response.QuizQuestionResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.instructor.InstructorQuizService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/instructor/courses/{courseId}/items/{itemId}/questions")
@RequiredArgsConstructor
@Tag(name = "Instructor - Quiz Questions", description = "Quiz question and option management")
public class InstructorQuizController {

    private final InstructorQuizService quizService;

    @Operation(summary = "List quiz questions",
            description = "Returns all questions with options for the quiz. " +
                          "Use this to load existing questions when resuming quiz creation.")
    @ApiResponse(responseCode = "200", description = "Questions returned")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping
    public ResponseEntity<ApiResult<List<QuizQuestionResponse>>> getQuestions(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {
        List<QuizQuestionResponse> data = quizService.getQuestions(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Quiz questions fetched").build());
    }

    @Operation(summary = "Add a question",
            description = "Adds a question to a QUIZ item. Options are required for SINGLE_SELECT, " +
                          "MULTI_SELECT, and TRUE_FALSE. SHORT_ANSWER requires no options.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Question added"),
        @ApiResponse(responseCode = "400", description = "Validation error or option rules violated"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, item, or quiz not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping
    public ResponseEntity<ApiResult<QuizQuestionResponse>> addQuestion(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<CreateQuestionRequest> request) {
        QuizQuestionResponse data = quizService.addQuestion(courseId, itemId, request.getInputData(), currentUser.getId());
        return ResponseEntity.status(201)
                .body(ApiResult.created(data).toBuilder()
                        .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "Update a question",
            description = "Performs a full replace of the question and all its options. " +
                          "questionType can be changed. Blocked if course is IN_REVIEW or section is PUBLISHED.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Question updated"),
        @ApiResponse(responseCode = "400", description = "Validation error or option rules violated"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, item, or question not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PutMapping("/{questionId}")
    public ResponseEntity<ApiResult<QuizQuestionResponse>> updateQuestion(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @PathVariable Long questionId,
            @RequestBody @Valid ApiRequest<UpdateQuestionRequest> request) {
        QuizQuestionResponse data = quizService.updateQuestion(courseId, itemId, questionId, request.getInputData(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "Delete a question", description = "Permanently deletes a question and all its options.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Question deleted"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, item, or question not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/{questionId}")
    public ResponseEntity<ApiResult<Void>> deleteQuestion(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @PathVariable Long questionId) {
        quizService.deleteQuestion(courseId, itemId, questionId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Question deleted").data(null).build());
    }

    @Operation(summary = "Reorder questions",
            description = "Reassigns sort order based on the provided ordered list of question IDs. " +
                          "Must include ALL and ONLY questions in the quiz. Blocked on PUBLISHED or IN_REVIEW courses.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Questions reordered"),
        @ApiResponse(responseCode = "400", description = "Duplicate IDs or missing/extra questions"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, item, or quiz not found"),
        @ApiResponse(responseCode = "409", description = "Course is published or under review")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PatchMapping("/reorder")
    public ResponseEntity<ApiResult<List<QuizQuestionResponse>>> reorderQuestions(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<ReorderQuestionsRequest> request) {
        List<QuizQuestionResponse> data = quizService.reorderQuestions(
                courseId, itemId, request.getInputData().getQuestionIds(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }
}
