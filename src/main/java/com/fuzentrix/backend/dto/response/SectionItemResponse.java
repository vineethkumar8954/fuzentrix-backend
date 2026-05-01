package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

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
}
