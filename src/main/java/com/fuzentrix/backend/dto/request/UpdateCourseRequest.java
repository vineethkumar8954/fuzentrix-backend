package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Request body for updating a course")
public class UpdateCourseRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title must be under 255 characters")
    @Schema(description = "Course title", example = "Advanced Java", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 5000, message = "Description must be under 5000 characters")
    @Schema(description = "Course description")
    private String description;

    @Schema(description = "S3 key for the course thumbnail image — must belong to this course",
            example = "courses/uuid/images/uuid.jpg")
    private String thumbnailImgKey;

    @Schema(description = "Controls whether students must complete items in order. Omit to leave unchanged.",
            example = "OPEN_ALL", allowableValues = {"SEQUENTIAL", "OPEN_ALL"})
    private CourseUnlockStrategy unlockStrategy;
}
