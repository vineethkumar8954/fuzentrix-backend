package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.request.admin.AdminItemStatusRequest;
import com.fuzentrix.backend.dto.request.admin.AdminScheduleRequest;
import com.fuzentrix.backend.dto.response.admin.AdminItemReviewQueueResponse;
import com.fuzentrix.backend.dto.response.admin.AdminReviewHistoryItemResponse;
import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminItemReviewService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/items")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('COURSE_REVIEW')")
@Validated
@Tag(name = "Admin - Item Review", description = "Admin item review queue, status transitions, and scheduling")
public class AdminItemReviewController {

    private final AdminItemReviewService itemReviewService;
    private final AdminPrincipalHelper principalHelper;

    @Operation(summary = "Get item review queue", description = "Returns paginated items in IN_REVIEW status, sorted by submission time.")
    @ApiResponse(responseCode = "200", description = "Review queue returned")
    @GetMapping("/review-queue")
    public ResponseEntity<ApiResult<Page<AdminItemReviewQueueResponse>>> getReviewQueue(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "asc") String sortDir) {

        return ResponseEntity.ok(ApiResult.ok(
                itemReviewService.getItemReviewQueue(page, size, sortDir)));
    }

    @Operation(summary = "Get item review history", description = "Returns paginated review log for a specific item.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Review history returned"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @GetMapping("/{itemId}/review-history")
    public ResponseEntity<ApiResult<Page<AdminReviewHistoryItemResponse>>> getReviewHistory(
            @PathVariable Long itemId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {

        return ResponseEntity.ok(ApiResult.ok(
                itemReviewService.getItemReviewHistory(itemId, page, size)));
    }

    @Operation(summary = "Review item", description = "Transitions an item to PUBLISHED, REJECTED, or NEEDS_REVISION. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item status updated"),
        @ApiResponse(responseCode = "400", description = "Invalid transition"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PatchMapping("/{itemId}/status")
    public ResponseEntity<ApiResult<Void>> reviewItem(
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<AdminItemStatusRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        itemReviewService.reviewItem(itemId, request.getInputData(), principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Item status updated").build());
    }

    @Operation(summary = "Update item schedule", description = "Sets or clears the availableAt date for a DIRECT-track published item.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Schedule updated"),
        @ApiResponse(responseCode = "400", description = "Item not schedulable"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PatchMapping("/{itemId}/schedule")
    public ResponseEntity<ApiResult<Void>> updateSchedule(
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<AdminScheduleRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            Authentication authentication) {

        itemReviewService.updateSchedule(itemId, request.getInputData(), principalHelper.getActorId(authentication));
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Schedule updated").build());
    }
}
