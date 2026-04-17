package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Section summary response")
public class SectionResponse {

    @Schema(description = "Section ID")
    private Long id;

    @Schema(description = "Section title")
    private String title;

    @Schema(description = "Section description")
    private String description;

    @Schema(description = "Sort order within the course")
    private Integer sortOrder;

    @Schema(description = "Current publish status", example = "DRAFT")
    private String status;

    @Schema(description = "Total number of non-deleted items in this section")
    private int itemCount;

    @Schema(description = "Number of published items in this section")
    private int publishedItemCount;
}
