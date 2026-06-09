package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.Map;

@Getter
@Setter
@Builder
@Schema(description = "Full item detail response including type-specific content fields")
public class ItemDetailResponse {

    @Schema(description = "Item ID")
    private Long id;

    @Schema(description = "Item title")
    private String title;

    @Schema(description = "Item type", example = "VIDEO")
    private String itemType;

    @Schema(description = "Sort order within the section")
    private Integer sortOrder;

    @Schema(description = "Current publish status", example = "DRAFT")
    private String status;

    @Schema(description = "Type-specific content fields. " +
            "VIDEO: {s3Key, durationSeconds, mediaAssetId, mediaAssetPublicId}. " +
            "RESOURCE: {fileUrl, resourceType}. " +
            "QUIZ: {passingScorePercentage, maxAttempts}. " +
            "CODING_TASK: {problemStatement, starterCode, expectedOutput}.")
    private Map<String, Object> content;

    @Schema(description = "Admin's revision note. Only present when status is NEEDS_REVISION.")
    private String revisionNote;

    @Schema(description = "Release track", example = "DIRECT")
    private String contentReleaseTrack;

    @Schema(description = "Planned release date. Null means immediately on publish.")
    private OffsetDateTime availableAt;
}
