package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.request.admin.AdminCompleteItemRequest;
import com.fuzentrix.backend.dto.request.admin.AdminProgressResetRequest;
import com.fuzentrix.backend.dto.response.admin.AdminProgressDetailResponse;
import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminProgressService;
import com.fuzentrix.backend.util.AdminPrincipalHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/enrollments/{enrollmentId}/progress")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
@Tag(name = "Admin - Progress", description = "Admin override of student progress: view, reset, and manually complete items")
public class AdminProgressController {

    private final AdminProgressService progressService;
    private final AdminPrincipalHelper principalHelper;

    @Operation(summary = "Get enrollment progress", description = "Returns detailed item-level progress for an enrollment.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Progress detail returned"),
        @ApiResponse(responseCode = "404", description = "Enrollment not found")
    })
    @GetMapping
    public ResponseEntity<ApiResult<AdminProgressDetailResponse>> getProgress(
            @PathVariable UUID enrollmentId) {

        return ResponseEntity.ok(ApiResult.ok(progressService.getEnrollmentProgress(enrollmentId)));
    }

    @Operation(summary = "Reset progress", description = "Wipes all item progress for an enrollment. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Progress reset"),
        @ApiResponse(responseCode = "404", description = "Enrollment not found")
    })
    @PostMapping("/reset")
    public ResponseEntity<ApiResult<Void>> resetProgress(
            @PathVariable UUID enrollmentId,
            @RequestBody @Valid ApiRequest<AdminProgressResetRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        progressService.resetProgress(enrollmentId, request.getInputData(), principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Progress reset").build());
    }

    @Operation(summary = "Override item completion", description = "Manually marks an item as complete or incomplete for an enrollment. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item completion updated"),
        @ApiResponse(responseCode = "404", description = "Enrollment or item not found")
    })
    @PatchMapping("/items/{itemId}/complete")
    public ResponseEntity<ApiResult<Void>> completeItem(
            @PathVariable UUID enrollmentId,
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<AdminCompleteItemRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        progressService.overrideItemCompletion(
                enrollmentId, itemId, request.getInputData(), principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Item marked complete").build());
    }

}
