package com.fuzentrix.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Request body for creating a new course section")
public class CreateSectionRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255)
    @Schema(description = "Section title", example = "Introduction to Java", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 5000)
    @Schema(description = "Optional section description")
    private String description;
}
