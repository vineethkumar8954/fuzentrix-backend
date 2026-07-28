package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.student.ExploreCourseOutlineResponse;
import com.fuzentrix.backend.dto.response.student.ExploreCourseSummaryResponse;
import com.fuzentrix.backend.dto.response.student.ResourceAccessResponse;
import com.fuzentrix.backend.dto.response.student.StudentStreamUrlResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.student.StudentExploreCourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/student/explore")
@RequiredArgsConstructor
@Tag(name = "Student Explore", description = "Browse and preview published courses without enrollment")
public class StudentExploreCourseController {

    private final StudentExploreCourseService exploreService;

    @Operation(summary = "List explorable courses",
               description = "Returns published courses the student is not actively enrolled in. Supports optional title search and pagination.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course list returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses")
    public ResponseEntity<ApiResult<List<ExploreCourseSummaryResponse>>> listExploreCourses(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {

        List<ExploreCourseSummaryResponse> data =
                exploreService.listExploreCourses(currentUser.getId(), search, page, size);
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Explore courses fetched").build());
    }

    @Operation(summary = "Get explore course outline",
               description = "Returns course outline with preview flags. Returns 403 if the student is already actively enrolled.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course outline returned"),
        @ApiResponse(responseCode = "403", description = "Already enrolled — use the enrolled course endpoint"),
        @ApiResponse(responseCode = "404", description = "Course not found or not published")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}")
    public ResponseEntity<ApiResult<ExploreCourseOutlineResponse>> getExploreCourseOutline(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId) {

        ExploreCourseOutlineResponse data =
                exploreService.getExploreCourseOutline(courseId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Explore course outline fetched").build());
    }

    @Operation(summary = "Get explore video stream URL",
               description = "Returns a signed CDN stream URL for a preview-enabled VIDEO item. Requires previewEnabled=true on the item.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Stream URL returned"),
        @ApiResponse(responseCode = "403", description = "Item not preview-enabled"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/stream")
    public ResponseEntity<ApiResult<StudentStreamUrlResponse>> getExploreStreamUrl(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        StudentStreamUrlResponse data =
                exploreService.getExploreStreamUrl(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Explore stream URL generated").build());
    }

    @Operation(summary = "Get explore resource access URL",
               description = "Returns a presigned S3 URL or external link for a preview-enabled RESOURCE item. Requires previewEnabled=true on the item.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resource URL returned"),
        @ApiResponse(responseCode = "403", description = "Item not preview-enabled"),
        @ApiResponse(responseCode = "404", description = "Item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    @GetMapping("/courses/{courseId}/items/{itemId}/resource")
    public ResponseEntity<ApiResult<ResourceAccessResponse>> getExploreResourceAccess(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {

        ResourceAccessResponse data =
                exploreService.getExploreResourceAccess(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Explore resource URL generated").build());
    }
}
