package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.InstructorDashboardSummaryResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.instructor.InstructorDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/instructor/dashboard")
@RequiredArgsConstructor
@Tag(name = "Instructor - Dashboard", description = "Aggregate dashboard summary for instructors")
public class InstructorDashboardController {

    private final InstructorDashboardService dashboardService;

    @Operation(summary = "Get dashboard summary",
               description = "Returns attention items, review-pending courses, and per-course item stats in a single call.")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/summary")
    public ResponseEntity<ApiResult<InstructorDashboardSummaryResponse>> getSummary(
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        InstructorDashboardSummaryResponse data = dashboardService.getSummary(currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }
}
