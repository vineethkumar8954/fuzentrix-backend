package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.response.admin.AdminAssignableCourseResponse;
import com.fuzentrix.backend.dto.request.admin.AdminEnrollUsersRequest;
import com.fuzentrix.backend.dto.request.admin.AdminEnrollmentStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollUsersResponse;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollmentDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollmentSummaryResponse;
import com.fuzentrix.backend.dto.response.admin.AdminMemberLookupResponse;
import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminEnrollmentService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/enrollments")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
@Validated
public class AdminEnrollmentController {

    private final AdminEnrollmentService enrollmentService;
    private final AdminPrincipalHelper principalHelper;

    @GetMapping("/members/lookup")
    public ResponseEntity<ApiResult<AdminMemberLookupResponse>> lookupMember(
            @RequestParam String identity) {

        return ResponseEntity.ok(ApiResult.ok(enrollmentService.lookupMemberByIdentity(identity)));
    }

    @GetMapping("/assignable-courses")
    public ResponseEntity<ApiResult<Page<AdminAssignableCourseResponse>>> listAssignableCourses(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "title") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {

        return ResponseEntity.ok(ApiResult.ok(
                enrollmentService.listAssignableCourses(search, page, size, sortBy, sortDir)));
    }

    @GetMapping
    public ResponseEntity<ApiResult<Page<AdminEnrollmentSummaryResponse>>> listEnrollments(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "enrolledAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        return ResponseEntity.ok(ApiResult.ok(
                enrollmentService.listEnrollments(userId, courseId, status, type, page, size, sortBy, sortDir)));
    }

    @GetMapping("/{enrollmentId}")
    public ResponseEntity<ApiResult<AdminEnrollmentDetailResponse>> getEnrollmentDetail(
            @PathVariable UUID enrollmentId) {

        return ResponseEntity.ok(ApiResult.ok(enrollmentService.getEnrollmentDetail(enrollmentId)));
    }

    @PostMapping
    public ResponseEntity<ApiResult<AdminEnrollUsersResponse>> enrollUsers(
            @RequestBody @Valid ApiRequest<AdminEnrollUsersRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        return ResponseEntity.ok(ApiResult.ok(
                enrollmentService.enrollUsers(request.getInputData(), principalHelper.getActorId(authentication), ip)));
    }

    @PatchMapping("/{enrollmentId}/status")
    public ResponseEntity<ApiResult<AdminEnrollmentDetailResponse>> updateStatus(
            @PathVariable UUID enrollmentId,
            @RequestBody @Valid ApiRequest<AdminEnrollmentStatusRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        return ResponseEntity.ok(ApiResult.ok(
                enrollmentService.updateEnrollmentStatus(
                        enrollmentId, request.getInputData(), principalHelper.getActorId(authentication), ip)));
    }
}
