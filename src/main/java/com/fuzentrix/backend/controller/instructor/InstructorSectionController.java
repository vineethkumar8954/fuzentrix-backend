package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CreateSectionRequest;
import com.fuzentrix.backend.dto.request.ReorderSectionsRequest;
import com.fuzentrix.backend.dto.request.UpdateSectionRequest;
import com.fuzentrix.backend.dto.response.SectionResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.instructor.InstructorSectionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/instructor/courses/{courseId}/sections")
@RequiredArgsConstructor
@Tag(name = "Instructor - Sections", description = "Section management within a course")
public class InstructorSectionController {

    private final InstructorSectionService sectionService;

    @Operation(summary = "Create a section", description = "Creates a new section in DRAFT status. Blocked if course is IN_REVIEW.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Section created"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Course is under review — mutations blocked")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping
    public ResponseEntity<ApiResult<SectionResponse>> createSection(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<CreateSectionRequest> request) {
        SectionResponse data = sectionService.createSection(courseId, request.getInputData(), currentUser.getId());
        return ResponseEntity.status(201)
                .body(ApiResult.created(data).toBuilder()
                        .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "List sections", description = "Returns all non-deleted sections for the course, ordered by sort order.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Section list returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAnyAuthority('COURSE_ACCESS','COURSE_MANAGE')")
    @GetMapping
    public ResponseEntity<ApiResult<List<SectionResponse>>> listSections(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId) {
        List<SectionResponse> data = sectionService.listSections(courseId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Update a section", description = "Updates section title and description. Blocked if course is IN_REVIEW or section is PUBLISHED on a PUBLISHED course.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Section updated"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course or section not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PutMapping("/{sectionId}")
    public ResponseEntity<ApiResult<SectionResponse>> updateSection(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long sectionId,
            @RequestBody @Valid ApiRequest<UpdateSectionRequest> request) {
        SectionResponse data = sectionService.updateSection(courseId, sectionId, request.getInputData(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "Delete a section", description = "Soft-deletes a section and all its items. Blocked if course is IN_REVIEW or section is PUBLISHED.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Section deleted"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course or section not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/{sectionId}")
    public ResponseEntity<ApiResult<Void>> deleteSection(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long sectionId) {
        sectionService.deleteSection(courseId, sectionId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Section deleted").data(null).build());
    }

    @Operation(summary = "Reorder sections",
            description = "Reassigns sort order based on the provided ordered list of section IDs. " +
                          "Must include ALL and ONLY non-deleted section IDs. Blocked on PUBLISHED or IN_REVIEW courses.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Sections reordered"),
        @ApiResponse(responseCode = "400", description = "Duplicate IDs or missing/extra sections"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Course is published or under review")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PatchMapping("/reorder")
    public ResponseEntity<ApiResult<List<SectionResponse>>> reorderSections(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<ReorderSectionsRequest> request) {
        List<SectionResponse> data = sectionService.reorderSections(courseId, request.getInputData().getSectionIds(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }
}
