package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.student.CourseReviewsResponse;
import com.fuzentrix.backend.dto.response.student.ItemReviewsResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.student.ItemReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/instructor")
@RequiredArgsConstructor
@Tag(name = "Instructor - Reviews", description = "Read-only view of student item reviews for course owners")
public class InstructorReviewController {

    private final ItemReviewService reviewService;

    @Operation(
        summary = "List course reviews",
        description = "Returns paginated student reviews for a course. Optionally filter by itemId or rating. " +
                      "Student identity is never included in the response.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Reviews returned"),
        @ApiResponse(responseCode = "403", description = "Not the course owner"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/courses/{courseId}/reviews")
    public ResponseEntity<ApiResult<CourseReviewsResponse>> getCourseReviews(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @Parameter(description = "Filter to a specific item") @RequestParam(required = false) Long itemId,
            @Parameter(description = "Filter by exact rating (1-5)") @RequestParam(required = false) Short rating,
            @Parameter(description = "Page number (0-based), optional") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, optional") @RequestParam(required = false) Integer size) {

        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, size, Sort.by("createdAt").descending())
                : Pageable.unpaged();
        CourseReviewsResponse data = reviewService.getCourseReviews(
                courseId, itemId, rating, pageable, currentUser.getId());

        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Reviews fetched").build());
    }

    @Operation(
        summary = "List item reviews",
        description = "Returns paginated student reviews for a specific item within a course. " +
                      "Item metadata (id, title, type) is included at the top level.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item reviews returned"),
        @ApiResponse(responseCode = "403", description = "Not the course owner"),
        @ApiResponse(responseCode = "404", description = "Course or item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/courses/{courseId}/items/{itemId}/reviews")
    public ResponseEntity<ApiResult<ItemReviewsResponse>> getItemReviews(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @Parameter(description = "Page number (0-based), optional") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, optional") @RequestParam(required = false) Integer size) {

        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, size, Sort.by("createdAt").descending())
                : Pageable.unpaged();
        ItemReviewsResponse data = reviewService.getItemReviews(
                courseId, itemId, pageable, currentUser.getId());

        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Item reviews fetched").build());
    }
}
