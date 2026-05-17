package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CreateCourseRequest;
import com.fuzentrix.backend.dto.request.StatusActionRequest;
import com.fuzentrix.backend.dto.request.UpdateCourseRequest;
import com.fuzentrix.backend.dto.response.CourseDetailResponse;
import com.fuzentrix.backend.dto.response.CourseResponse;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.instructor.InstructorCourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/instructor")
@RequiredArgsConstructor
@Tag(name = "Instructor - Courses", description = "Course lifecycle management for instructors")
public class InstructorCourseController {

    private final InstructorCourseService courseService;

    @Operation(summary = "Create a course", description = "Creates a new course in DRAFT status")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Course created"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping("/courses")
    public ResponseEntity<ApiResult<CourseResponse>> createCourse(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestBody @Valid ApiRequest<CreateCourseRequest> request) {
        CourseResponse data = courseService.createCourse(request.getInputData(), currentUser.getId());
        return ResponseEntity.status(201)
                .body(ApiResult.created(data).toBuilder()
                        .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "List or search courses",
            description = "Lists all courses for the instructor with optional status filter or full-text search. " +
                          "Cannot combine 'search' and 'status' in the same request.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course list returned"),
        @ApiResponse(responseCode = "400", description = "Invalid parameters")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/courses")
    public ResponseEntity<ApiResult<List<CourseResponse>>> listCourses(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @Parameter(description = "Filter by publish status") @RequestParam(required = false) PublishStatus status,
            @Parameter(description = "Full-text search query (2–100 chars)") @RequestParam(required = false) String search,
            @Parameter(description = "Page number (0-based), optional") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, optional") @RequestParam(required = false) Integer size) {

        if (search != null && status != null) {
            throw new BadRequestException("Cannot combine search and status filter");
        }

        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, size, Sort.by("createdAt").descending())
                : Pageable.unpaged();

        List<CourseResponse> results = (search != null && !search.isBlank())
                ? courseService.searchCourses(currentUser.getId(), search, pageable)
                : courseService.listCourses(currentUser.getId(), status, pageable);

        return ResponseEntity.ok(ApiResult.ok(results));
    }

    @Operation(summary = "Get course detail", description = "Returns full course detail including section outline with item counts")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course detail returned"),
        @ApiResponse(responseCode = "403", description = "Not authorized for this course"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/courses/{courseId}")
    public ResponseEntity<ApiResult<CourseDetailResponse>> getCourse(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable java.util.UUID courseId) {
        CourseDetailResponse data = courseService.getCourse(courseId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Update course", description = "Updates course metadata. Blocked if course is IN_REVIEW or PUBLISHED.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course updated"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Not authorized"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Cannot update course in current status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PutMapping("/courses/{courseId}")
    public ResponseEntity<ApiResult<CourseResponse>> updateCourse(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable java.util.UUID courseId,
            @RequestBody @Valid ApiRequest<UpdateCourseRequest> request) {
        CourseResponse data = courseService.updateCourse(courseId, request.getInputData(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "Delete course", description = "Soft-deletes a course (sets is_deleted = true)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Course deleted"),
        @ApiResponse(responseCode = "403", description = "Not authorized"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/courses/{courseId}")
    public ResponseEntity<ApiResult<Void>> deleteCourse(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable java.util.UUID courseId) {
        courseService.deleteCourse(courseId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Course deleted").data(null).build());
    }

    @Operation(summary = "Update course status",
            description = "Performs a status transition on the course via the state machine. " +
                          "Valid transitions: DRAFT→IN_REVIEW (SUBMIT_FOR_REVIEW), " +
                          "IN_REVIEW→PUBLISHED (APPROVE), IN_REVIEW→NEEDS_REVISION (REQUEST_REVISION), " +
                          "PUBLISHED→DRAFT (UNPUBLISH, admin only).")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Status updated"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions for this action"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Transition not allowed from current status")
    })
    @PreAuthorize("hasAnyAuthority('COURSE_MANAGE','COURSE_REVIEW')")
    @PatchMapping("/courses/{courseId}/status")
    public ResponseEntity<ApiResult<CourseResponse>> updateStatus(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable java.util.UUID courseId,
            @RequestBody @Valid ApiRequest<StatusActionRequest> request) {
        CourseResponse data = courseService.updateStatus(courseId, request.getInputData().getAction(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }
}
