package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.admin.AdminItemPreviewResponse;
import com.fuzentrix.backend.service.admin.AdminItemPreviewService;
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
public class AdminItemPreviewController {

    private final AdminItemPreviewService itemPreviewService;

    @GetMapping("/{courseId}/items/{itemId}/preview")
    @PreAuthorize("hasAnyAuthority('COURSE_REVIEW', 'ALL_COURSES_PREVIEW')")
    public ResponseEntity<ApiResult<AdminItemPreviewResponse>> previewItem(
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        return ResponseEntity.ok(ApiResult.ok(itemPreviewService.previewItem(courseId, itemId)));
    }
}
