package com.fuzentrix.backend.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.student.SubmitQuizRequest;
import com.fuzentrix.backend.dto.request.student.SubmitReviewRequest;
import com.fuzentrix.backend.dto.request.student.VideoProgressRequest;
import com.fuzentrix.backend.dto.response.student.AttemptStateResponse;
import com.fuzentrix.backend.dto.response.student.CourseOutlineResponse;
import com.fuzentrix.backend.dto.response.student.EnrolledCourseResponse;
import com.fuzentrix.backend.dto.response.student.ItemDetailResponse;
import com.fuzentrix.backend.dto.response.student.QuizAttemptListItemResponse;
import com.fuzentrix.backend.dto.response.student.ResourceAccessResponse;
import com.fuzentrix.backend.dto.response.student.ResourceCompletionResponse;
import com.fuzentrix.backend.dto.response.student.ReviewResponse;
import com.fuzentrix.backend.dto.response.student.StartAttemptResponse;
import com.fuzentrix.backend.dto.response.student.StudentStreamUrlResponse;
import com.fuzentrix.backend.dto.response.student.SubmitAttemptResponse;
import com.fuzentrix.backend.dto.response.student.VideoProgressResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.student.ItemReviewService;
import com.fuzentrix.backend.service.student.QuizAttemptService;
import com.fuzentrix.backend.service.student.ResourceProgressService;
import com.fuzentrix.backend.service.student.StudentCourseService;
import com.fuzentrix.backend.service.student.StudentItemService;
import com.fuzentrix.backend.service.student.VideoProgressService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/student")
@RequiredArgsConstructor
@Tag(name = "Student", description = "Student course access and progress endpoints")
public class StudentController {

    private final StudentCourseService courseService;
    private final StudentItemService itemService;
    private final VideoProgressService videoProgressService;
    private final ResourceProgressService resourceProgressService;
    private final QuizAttemptService quizAttemptService;
    private final ItemReviewService reviewService;

    @Operation(summary = "List enrolled courses", description = "Returns all enrolled courses. Supports optional search on title. Pass page+size to paginate.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Enrolled courses returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses")
    public ResponseEntity<ApiResult<List<EnrolledCourseResponse>>> listEnrolledCourses(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {

        List<EnrolledCourseResponse> data = courseService.listEnrolledCourses(currentUser.getId(), search, page, size);
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Enrolled courses fetched").build());
    }

    @Operation(summary = "Get course outline", description = "Returns full course outline with sections, items, and unlock state.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course outline returned"),
        @ApiResponse(responseCode = "401", description = "Not enrolled"),
        @ApiResponse(responseCode = "404", description = "Course not found or not published")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}")
    public ResponseEntity<ApiResult<CourseOutlineResponse>> getCourseOutline(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId) {

        CourseOutlineResponse data = courseService.getCourseOutline(courseId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Course outline fetched").build());
    }

    @Operation(summary = "Get item detail", description = "Returns polymorphic item detail. Updates last_accessed_at on every call.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item detail returned"),
        @ApiResponse(responseCode = "403", description = "Item is locked or enrollment revoked"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}")
    public ResponseEntity<ApiResult<ItemDetailResponse>> getItemDetail(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        ItemDetailResponse data = itemService.getItemDetail(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Item detail fetched").build());
    }

    @Operation(summary = "Get video stream URL", description = "Returns CDN manifest URL and signed token for video playback.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Stream URL returned"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked"),
        @ApiResponse(responseCode = "404", description = "Item not found or not a video")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/stream")
    public ResponseEntity<ApiResult<StudentStreamUrlResponse>> getStreamUrl(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        StudentStreamUrlResponse data = itemService.getStreamUrl(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Stream URL generated").build());
    }

    @Operation(summary = "Get resource access URL", description = "Returns presigned S3 URL for file resources, or external URL for LINK type.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resource URL returned"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked"),
        @ApiResponse(responseCode = "404", description = "Item not found or not a resource")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/resource")
    public ResponseEntity<ApiResult<ResourceAccessResponse>> getResourceAccess(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        ResourceAccessResponse data = itemService.getResourceAccess(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Resource URL generated").build());
    }

    @Operation(summary = "Record video heartbeat", description = "Updates video watch position and triggers completion check.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Progress updated"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/courses/{courseId}/items/{itemId}/progress/video")
    public ResponseEntity<ApiResult<VideoProgressResponse>> recordVideoProgress(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestBody @Valid VideoProgressRequest request) {

        VideoProgressResponse data = videoProgressService.recordHeartbeat(
                courseId, itemId, currentUser.getId(), request);
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Video progress updated").build());
    }

    @Operation(summary = "Mark resource complete", description = "Explicitly marks a resource item as completed.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resource marked complete"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/courses/{courseId}/items/{itemId}/progress/resource/complete")
    public ResponseEntity<ApiResult<ResourceCompletionResponse>> markResourceComplete(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        ResourceCompletionResponse data = resourceProgressService.markComplete(
                courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Resource marked complete").build());
    }

    @Operation(summary = "List quiz attempts", description = "Returns all submitted attempts for this quiz item, ordered by attempt number.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Attempts returned"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/quiz-attempts")
    public ResponseEntity<ApiResult<List<QuizAttemptListItemResponse>>> listAttempts(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        List<QuizAttemptListItemResponse> data = quizAttemptService.listAttempts(
                courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Quiz attempts fetched").build());
    }

    @Operation(summary = "Start or resume quiz attempt",
               description = "Idempotent. Creates a new attempt or resumes an existing open attempt. Returns 201 for new, 200 for resume.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Existing attempt resumed"),
        @ApiResponse(responseCode = "201", description = "New attempt started"),
        @ApiResponse(responseCode = "400", description = "No more attempts allowed"),
        @ApiResponse(responseCode = "403", description = "Item locked or enrollment revoked")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/courses/{courseId}/items/{itemId}/quiz-attempts")
    public ResponseEntity<ApiResult<StartAttemptResponse>> startAttempt(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        QuizAttemptService.AttemptStartResult result = quizAttemptService
                .startOrResumeAttemptWithStatus(courseId, itemId, currentUser.getId());

        ApiResult<StartAttemptResponse> body = ApiResult.<StartAttemptResponse>builder()
                .success(true)
                .statusCode(result.created() ? 201 : 200)
                .message(result.created() ? "Quiz attempt started" : "Quiz attempt resumed")
                .data(result.response())
                .build();

        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(body);
    }

    @Operation(summary = "Get attempt state", description = "Returns result state of a submitted or revealed attempt.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Attempt state returned"),
        @ApiResponse(responseCode = "403", description = "Attempt belongs to another user"),
        @ApiResponse(responseCode = "404", description = "Attempt not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/quiz-attempts/{attemptId}")
    public ResponseEntity<ApiResult<AttemptStateResponse>> getAttemptState(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable Long attemptId) {

        AttemptStateResponse data = quizAttemptService.getAttemptState(attemptId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Attempt state fetched").build());
    }

    @Operation(summary = "Submit quiz attempt", description = "Submits all answers for the open attempt. Single payload with all answers.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Attempt submitted — score returned"),
        @ApiResponse(responseCode = "400", description = "Attempt already submitted or validation error"),
        @ApiResponse(responseCode = "404", description = "Attempt not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/quiz-attempts/{attemptId}/submit")
    public ResponseEntity<ApiResult<SubmitAttemptResponse>> submitAttempt(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable Long attemptId,
            @RequestBody @Valid ApiRequest<SubmitQuizRequest> request) {

        SubmitAttemptResponse data = quizAttemptService.submitAttempt(
                attemptId, currentUser.getId(), request.getInputData());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Quiz submitted")
                .requestToken(request.getRequestToken())
                .build());
    }

    @Operation(summary = "Reveal answers", description = "Irreversibly reveals correct answers. No further attempts allowed after this.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Answers revealed"),
        @ApiResponse(responseCode = "400", description = "Attempt not yet submitted"),
        @ApiResponse(responseCode = "404", description = "Attempt not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/quiz-attempts/{attemptId}/reveal")
    public ResponseEntity<ApiResult<AttemptStateResponse>> revealAnswers(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable Long attemptId) {

        AttemptStateResponse data = quizAttemptService.revealAnswers(attemptId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Answers revealed").build());
    }

    @Operation(summary = "Submit or update review", description = "Upserts a review. Returns 201 on first submission, 200 on update.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review updated"),
        @ApiResponse(responseCode = "201", description = "Review submitted"),
        @ApiResponse(responseCode = "400", description = "Validation error or item not completable")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/courses/{courseId}/items/{itemId}/review")
    public ResponseEntity<ApiResult<ReviewResponse>> upsertReview(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<SubmitReviewRequest> request) {

        Map.Entry<ReviewResponse, HttpStatus> result = reviewService.upsertReview(
                courseId, itemId, currentUser.getId(), request.getInputData());

        ApiResult<ReviewResponse> body = ApiResult.<ReviewResponse>builder()
                .success(true)
                .statusCode(result.getValue().value())
                .message("Review saved")
                .data(result.getKey())
                .build();

        return ResponseEntity.status(result.getValue()).body(body);
    }

    @Operation(summary = "Get own review", description = "Returns the student's own review for this item. 404 if not yet reviewed.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review returned"),
        @ApiResponse(responseCode = "404", description = "No review submitted yet")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/review")
    public ResponseEntity<ApiResult<ReviewResponse>> getOwnReview(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        ReviewResponse data = reviewService.getOwnReview(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Review fetched").build());
    }

    @Operation(summary = "Delete own review", description = "Hard-deletes the student's own review. 404 if none exists.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review deleted"),
        @ApiResponse(responseCode = "404", description = "No review to delete")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @DeleteMapping("/courses/{courseId}/items/{itemId}/review")
    public ResponseEntity<ApiResult<Void>> deleteOwnReview(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        reviewService.deleteOwnReview(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Review deleted").data(null).build());
    }

    @Operation(summary = "Activity heartbeat", description = "No-op endpoint used to keep active student sessions fresh.")
    @ApiResponse(responseCode = "204", description = "Activity acknowledged")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @PostMapping("/activity/heartbeat")
    public ResponseEntity<Void> activityHeartbeat() {
        return ResponseEntity.noContent().build();
    }
}
