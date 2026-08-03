package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.request.admin.AdminCourseStatusRequest;
import com.fuzentrix.backend.dto.request.admin.AdminItemStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminCourseDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminCourseSummaryResponse;
import com.fuzentrix.backend.dto.response.admin.AdminReviewHistoryItemResponse;
import com.fuzentrix.backend.dto.response.admin.AdminSectionDeletionQueueResponse;
import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminCourseService;
import com.fuzentrix.backend.util.AdminPrincipalHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/courses")
@RequiredArgsConstructor
@Validated
@Tag(name = "Admin - Courses", description = "Admin course review, status management, and deletion operations")
public class AdminCourseController {

    private final AdminCourseService courseService;
    private final AdminPrincipalHelper principalHelper;

    @Operation(summary = "List courses", description = "Paginated course list with optional filters for search, status, author, and deletion state.")
    @ApiResponse(responseCode = "200", description = "Course page returned")
    @GetMapping
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW', 'COURSE_MANAGE')")
    public ResponseEntity<ApiResult<Page<AdminCourseSummaryResponse>>> listCourses(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID authorId,
            @RequestParam(defaultValue = "true") boolean isDeleted,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        return ResponseEntity.ok(ApiResult.ok(
                courseService.listCourses(search, status, authorId, isDeleted, page, size, sortBy, sortDir)));
    }

    @Operation(summary = "Get section deletion queue", description = "Returns sections in PENDING_DELETE status awaiting admin approval.")
    @ApiResponse(responseCode = "200", description = "Deletion queue returned")
    @GetMapping("/sections/deletion-queue")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<List<AdminSectionDeletionQueueResponse>>> getSectionDeletionQueue() {
        return ResponseEntity.ok(ApiResult.ok(courseService.getSectionDeletionQueue()));
    }

    // NOTE: /review-queue must be declared BEFORE /{courseId} to avoid path conflict
    @Operation(summary = "Get course detail", description = "Returns full course detail including all sections and items for admin review.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course detail returned"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @GetMapping("/{courseId}")
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW', 'COURSE_MANAGE')")
    public ResponseEntity<ApiResult<AdminCourseDetailResponse>> getCourseDetail(
            @PathVariable UUID courseId) {

        return ResponseEntity.ok(ApiResult.ok(courseService.getCourseDetail(courseId)));
    }

    @Operation(summary = "Get course review history", description = "Returns paginated admin review log entries for a course.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review history returned"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @GetMapping("/{courseId}/review-history")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<Page<AdminReviewHistoryItemResponse>>> getReviewHistory(
            @PathVariable UUID courseId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {

        return ResponseEntity.ok(ApiResult.ok(courseService.getReviewHistory(courseId, page, size)));
    }

    @Operation(summary = "Update course status", description = "Transitions a course to PUBLISHED, REJECTED, or NEEDS_REVISION. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Status updated"),
        @ApiResponse(responseCode = "400", description = "Invalid status transition"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PatchMapping("/{courseId}/status")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<AdminCourseDetailResponse>> updateCourseStatus(
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<AdminCourseStatusRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        return ResponseEntity.ok(ApiResult.ok(
                courseService.updateCourseStatus(courseId, request.getInputData(), principalHelper.getActorId(authentication), ip)));
    }

    @Operation(summary = "Delete course", description = "Soft-deletes a course (sets isDeleted=true) and revokes all active enrollments. Requires COURSE_DELETE authority. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course deleted"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @DeleteMapping("/{courseId}")
    @PreAuthorize("hasAuthority('COURSE_DELETE')")
    public ResponseEntity<ApiResult<Void>> deleteCourse(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        courseService.deleteCourse(courseId, principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Course deleted").build());
    }

    @Operation(summary = "Restore deleted course", description = "Restores a soft-deleted course back to DRAFT. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course restored"),
        @ApiResponse(responseCode = "400", description = "Course is not deleted"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PostMapping("/{courseId}/restore")
    @PreAuthorize("hasAuthority('COURSE_DELETE')")
    public ResponseEntity<ApiResult<AdminCourseDetailResponse>> restoreCourse(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        return ResponseEntity.ok(ApiResult.ok(
                courseService.restoreCourse(courseId, principalHelper.getActorId(authentication), ip)));
    }

    @Operation(summary = "Update section status", description = "Approves or rejects a section deletion request (PENDING_DELETE → deleted or DRAFT).")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Section status updated"),
        @ApiResponse(responseCode = "400", description = "Invalid status transition"),
        @ApiResponse(responseCode = "404", description = "Course or section not found")
    })
    @PatchMapping("/{courseId}/sections/{sectionId}/status")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<Void>> updateSectionStatus(
            @PathVariable UUID courseId,
            @PathVariable Long sectionId,
            @RequestBody @Valid ApiRequest<AdminItemStatusRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        courseService.updateSectionStatus(courseId, sectionId, request.getInputData(), principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Section status updated").build());
    }

}
