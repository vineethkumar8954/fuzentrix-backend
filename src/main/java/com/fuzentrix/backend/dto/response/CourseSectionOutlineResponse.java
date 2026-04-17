package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Section outline entry within a course detail response")
public class CourseSectionOutlineResponse {

    @Schema(description = "Section ID")
    private Long sectionId;

    @Schema(description = "Section title")
    private String title;

    @Schema(description = "Sort order within the course")
    private Integer sortOrder;

    @Schema(description = "Section publish status", example = "DRAFT")
    private String status;

    @Schema(description = "Total number of items in this section")
    private Long itemCount;

    @Schema(description = "Number of published items in this section")
    private Long publishedItemCount;
}
