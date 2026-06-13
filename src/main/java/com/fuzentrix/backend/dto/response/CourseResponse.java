package com.fuzentrix.backend.dto.response;

import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
@Schema(description = "Course summary response")
public class CourseResponse {

    @Schema(description = "Course ID")
    private UUID id;

    @Schema(description = "Course title")
    private String title;

    @Schema(description = "Course description")
    private String description;

    @Schema(description = "Current publish status", example = "DRAFT")
    private String status;

    @Schema(description = "How course content is unlocked for students", example = "SEQUENTIAL")
    private CourseUnlockStrategy unlockStrategy;

    @Schema(description = "S3 key of the course thumbnail image")
    private String thumbnailImgKey;

    @Schema(description = "Timestamp when the course was created")
    private OffsetDateTime createdAt;
}
