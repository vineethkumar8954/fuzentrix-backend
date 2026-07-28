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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Admin - Enrollments", description = "Admin enrollment management: lookup, enroll, revoke, and progress operations")
public class AdminEnrollmentController {

    private final AdminEnrollmentService enrollmentService;
    private final AdminPrincipalHelper principalHelper;

    @Operation(summary = "Lookup member", description = "Finds a user by email, username, or publicId for use in enrollment forms.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Member found"),
        @ApiResponse(responseCode = "404", description = "No user matches the identity")
    })
    @GetMapping("/members/lookup")
    public ResponseEntity<ApiResult<AdminMemberLookupResponse>> lookupMember(
            @RequestParam String identity) {

        return ResponseEntity.ok(ApiResult.ok(enrollmentService.lookupMemberByIdentity(identity)));
    }

    @Operation(summary = "List assignable courses", description = "Returns published courses that can be manually assigned to users.")
    @ApiResponse(responseCode = "200", description = "Assignable course page returned")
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

    @Operation(summary = "List enrollments", description = "Paginated enrollment list filterable by userId, courseId, status, or type.")
    @ApiResponse(responseCode = "200", description = "Enrollment page returned")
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

    @Operation(summary = "Get enrollment detail", description = "Returns full enrollment detail including progress snapshot.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Enrollment detail returned"),
        @ApiResponse(responseCode = "404", description = "Enrollment not found")
    })
    @GetMapping("/{enrollmentId}")
    public ResponseEntity<ApiResult<AdminEnrollmentDetailResponse>> getEnrollmentDetail(
            @PathVariable UUID enrollmentId) {

        return ResponseEntity.ok(ApiResult.ok(enrollmentService.getEnrollmentDetail(enrollmentId)));
    }

    @Operation(summary = "Enroll users", description = "Bulk-enrolls one or more users into a course. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Enrollment results returned (per-user success/skip)"),
        @ApiResponse(responseCode = "400", description = "Validation error")
    })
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

    @Operation(summary = "Update enrollment status", description = "Activates, pauses, or revokes an enrollment. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Status updated"),
        @ApiResponse(responseCode = "400", description = "Invalid transition"),
        @ApiResponse(responseCode = "404", description = "Enrollment not found")
    })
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
