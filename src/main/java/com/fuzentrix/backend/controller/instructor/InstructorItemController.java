package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CreateItemRequest;
import com.fuzentrix.backend.dto.request.ReorderItemsRequest;
import com.fuzentrix.backend.dto.request.UpdateItemRequest;
import com.fuzentrix.backend.dto.response.ItemDetailResponse;
import com.fuzentrix.backend.dto.response.SectionItemResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.instructor.InstructorItemService;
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
@RequestMapping("/api/v1/instructor/courses/{courseId}")
@RequiredArgsConstructor
@Tag(name = "Instructor - Items", description = "Section item management (VIDEO, RESOURCE, QUIZ, CODING_TASK)")
public class InstructorItemController {

    private final InstructorItemService itemService;

    @Operation(summary = "Create an item",
            description = "Creates a new item under a section and initialises the associated content row. " +
                          "Set only the content fields relevant to the itemType.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Item created"),
        @ApiResponse(responseCode = "400", description = "Validation error or media asset not ready"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, section, or media asset not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping("/sections/{sectionId}/items")
    public ResponseEntity<ApiResult<SectionItemResponse>> createItem(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long sectionId,
            @RequestBody @Valid ApiRequest<CreateItemRequest> request) {
        SectionItemResponse data = itemService.createItem(courseId, sectionId, request.getInputData(), currentUser.getId());
        return ResponseEntity.status(201)
                .body(ApiResult.created(data).toBuilder()
                        .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "List items in a section", description = "Returns all non-deleted items ordered by sort order. No content payload included.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item list returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course or section not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/sections/{sectionId}/items")
    public ResponseEntity<ApiResult<List<SectionItemResponse>>> listItems(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long sectionId) {
        List<SectionItemResponse> data = itemService.listItems(courseId, sectionId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Get item detail", description = "Returns full item detail including type-specific content fields.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item detail returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course or item not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/items/{itemId}")
    public ResponseEntity<ApiResult<ItemDetailResponse>> getItem(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {
        ItemDetailResponse data = itemService.getItem(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Update an item",
            description = "Updates item title and content fields. itemType cannot be changed. " +
                          "Blocked if the item is IN_REVIEW.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item updated"),
        @ApiResponse(responseCode = "400", description = "Validation error or media asset not ready"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course, item, or media asset not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PutMapping("/items/{itemId}")
    public ResponseEntity<ApiResult<SectionItemResponse>> updateItem(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestBody @Valid ApiRequest<UpdateItemRequest> request) {
        SectionItemResponse data = itemService.updateItem(courseId, itemId, request.getInputData(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }

    @Operation(summary = "Delete an item", description = "Soft-deletes an item. Blocked if item is IN_REVIEW or PUBLISHED, or if students have completed it.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Item deleted"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course or item not found"),
        @ApiResponse(responseCode = "409", description = "Mutation blocked by course/section status")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/items/{itemId}")
    public ResponseEntity<ApiResult<Void>> deleteItem(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId) {
        itemService.deleteItem(courseId, itemId, currentUser.getId());
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Item deleted").data(null).build());
    }

    @Operation(summary = "Submit item for review or withdraw",
            description = "SUBMIT_FOR_REVIEW: DRAFT/NEEDS_REVISION → IN_REVIEW. WITHDRAW: IN_REVIEW → DRAFT.")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PatchMapping("/items/{itemId}/status")
    public ResponseEntity<ApiResult<SectionItemResponse>> updateItemStatus(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long itemId,
            @RequestParam String action) {
        SectionItemResponse data = itemService.updateItemStatus(courseId, itemId, action, currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Reorder items in a section",
            description = "Reassigns sort order based on the provided ordered list of item IDs. " +
                          "Must include ALL and ONLY non-deleted item IDs. Blocked on PUBLISHED courses.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Items reordered"),
        @ApiResponse(responseCode = "400", description = "Duplicate IDs or missing/extra items"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found"),
        @ApiResponse(responseCode = "409", description = "Course is published or under review")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PatchMapping("/sections/{sectionId}/items/reorder")
    public ResponseEntity<ApiResult<List<SectionItemResponse>>> reorderItems(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long sectionId,
            @RequestBody @Valid ApiRequest<ReorderItemsRequest> request) {
        List<SectionItemResponse> data = itemService.reorderItems(courseId, sectionId, request.getInputData().getItemIds(), currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken()).build());
    }
}
