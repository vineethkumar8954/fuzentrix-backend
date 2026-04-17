package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CreateSectionRequest;
import com.fuzentrix.backend.dto.request.ReorderSectionsRequest;
import com.fuzentrix.backend.dto.request.UpdateSectionRequest;
import com.fuzentrix.backend.dto.response.SectionResponse;
import com.fuzentrix.backend.service.instructor.InstructorSectionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/instructor/courses/{courseId}/sections")
@PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Instructor - Sections", description = "Section management within a course")
public class InstructorSectionController {

    private final InstructorSectionService sectionService;

    // TODO: replace with JWT-extracted userId
    private static final UUID CURRENT_USER_ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");

    @Operation(summary = "Create a section", description = "Creates a new section in DRAFT status. Blocked if course is IN_REVIEW.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Section created"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Course is under review — mutations blocked")
    })
    @PostMapping
    public ResponseEntity<ApiResult<SectionResponse>> createSection(
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<CreateSectionRequest> request) {
        SectionResponse data = sectionService.createSection(courseId, request.getInputData(), CURRENT_USER_ID);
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
    @GetMapping
    public ResponseEntity<ApiResult<List<SectionResponse>>> listSections(
            @PathVariable UUID courseId) {
        List<SectionResponse> data = sectionService.listSections(courseId, CURRENT_USER_ID);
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
    @PutMapping("/{sectionId}")
    public ResponseEntity<ApiResult<SectionResponse>> updateSection(
            @PathVariable UUID courseId,
            @PathVariable Long sectionId,
            @RequestBody @Valid ApiRequest<UpdateSectionRequest> request) {
        SectionResponse data = sectionService.updateSection(courseId, sectionId, request.getInputData(), CURRENT_USER_ID);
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
    @DeleteMapping("/{sectionId}")
    public ResponseEntity<ApiResult<Void>> deleteSection(
            @PathVariable UUID courseId,
            @PathVariable Long sectionId) {
        sectionService.deleteSection(courseId, sectionId, CURRENT_USER_ID);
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
    @PatchMapping("/reorder")
    public ResponseEntity<ApiResult<List<SectionResponse>>> reorderSections(
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<ReorderSectionsRequest> request) {
        List<SectionResponse> data = sectionService.reorderSections(courseId, request.getInputData().getSectionIds(), CURRENT_USER_ID);
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }
}
