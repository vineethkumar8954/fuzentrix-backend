package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.admin.AdminItemPreviewResponse;
import com.fuzentrix.backend.service.admin.AdminItemPreviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/courses")
@RequiredArgsConstructor
@Validated
@Tag(name = "Admin - Item Preview", description = "Admin preview of course items prior to publish decision")
public class AdminItemPreviewController {

    private final AdminItemPreviewService itemPreviewService;

    @Operation(summary = "Preview item", description = "Returns full item content for admin review, regardless of publish status.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item preview returned"),
        @ApiResponse(responseCode = "404", description = "Course or item not found")
    })
    @GetMapping("/{courseId}/items/{itemId}/preview")
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW')")
    public ResponseEntity<ApiResult<AdminItemPreviewResponse>> previewItem(
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        return ResponseEntity.ok(ApiResult.ok(itemPreviewService.previewItem(courseId, itemId)));
    }
}
