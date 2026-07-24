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
public class AdminCourseController {

    private final AdminCourseService courseService;
    private final AdminPrincipalHelper principalHelper;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW')")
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

    @GetMapping("/sections/deletion-queue")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<List<AdminSectionDeletionQueueResponse>>> getSectionDeletionQueue() {
        return ResponseEntity.ok(ApiResult.ok(courseService.getSectionDeletionQueue()));
    }

    // NOTE: /review-queue must be declared BEFORE /{courseId} to avoid path conflict
    @GetMapping("/{courseId}")
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW')")
    public ResponseEntity<ApiResult<AdminCourseDetailResponse>> getCourseDetail(
            @PathVariable UUID courseId) {

        return ResponseEntity.ok(ApiResult.ok(courseService.getCourseDetail(courseId)));
    }

    @GetMapping("/{courseId}/review-history")
    @PreAuthorize("hasAuthority('COURSE_REVIEW')")
    public ResponseEntity<ApiResult<Page<AdminReviewHistoryItemResponse>>> getReviewHistory(
            @PathVariable UUID courseId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {

        return ResponseEntity.ok(ApiResult.ok(courseService.getReviewHistory(courseId, page, size)));
    }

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
