package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
@Schema(description = "Section item summary (no content payload)")
public class SectionItemResponse {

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

    @Schema(description = "Release track", example = "DIRECT")
    private String contentReleaseTrack;

    @Schema(description = "Planned release date. Null means immediately on publish.")
    private OffsetDateTime availableAt;

    @Schema(description = "Whether this item is previewable without enrollment (VIDEO and RESOURCE only)")
    private Boolean previewEnabled;

    @Schema(description = "ID of creator user")
    private UUID createdById;

    @Schema(description = "Full name of creator user")
    private String createdByName;

    @Schema(description = "Email of creator user")
    private String createdByEmail;

    @Schema(description = "Item creation timestamp")
    private OffsetDateTime createdAt;

    @Schema(description = "ID of last editor user")
    private UUID updatedById;

    @Schema(description = "Full name of last editor user")
    private String updatedByName;

    @Schema(description = "Email of last editor user")
    private String updatedByEmail;

    @Schema(description = "Item last updated timestamp")
    private OffsetDateTime updatedAt;
}
