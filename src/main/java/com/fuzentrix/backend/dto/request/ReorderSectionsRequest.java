package com.fuzentrix.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Schema(description = "Request body for reordering sections within a course")
public class ReorderSectionsRequest {

    @NotNull
    @NotEmpty(message = "sectionIds must not be empty")
    @Schema(description = "All non-deleted section IDs in the desired order",
            example = "[3, 1, 2]", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<Long> sectionIds;
}
