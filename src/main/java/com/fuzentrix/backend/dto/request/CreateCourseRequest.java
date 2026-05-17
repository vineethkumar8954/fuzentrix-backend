package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Request body for creating a new course")
public class CreateCourseRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title must be under 255 characters")
    @Schema(description = "Course title", example = "Introduction to Java", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 5000, message = "Description must be under 5000 characters")
    @Schema(description = "Course description", example = "A beginner-friendly Java course")
    private String description;

    @Schema(description = "Controls whether students must complete items in order. Defaults to SEQUENTIAL if omitted.",
            example = "SEQUENTIAL", allowableValues = {"SEQUENTIAL", "OPEN_ALL"})
    private CourseUnlockStrategy unlockStrategy;
}
