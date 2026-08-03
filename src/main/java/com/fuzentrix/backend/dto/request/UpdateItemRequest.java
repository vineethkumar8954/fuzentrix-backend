package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.ContentReleaseTrack;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Schema(description = "Request body for updating a section item. itemType cannot be changed after creation.")
public class UpdateItemRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255)
    @Schema(description = "Item title", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "Media asset public UUID — for VIDEO or RESOURCE (media file)")
    private UUID mediaAssetPublicId;

    @Schema(description = "External URL — for RESOURCE LINK type")
    private String fileUrl;

    @Schema(description = "Resource type string (PDF, LINK, DOCUMENT, ARCHIVE)")
    private String resourceType;

    @Schema(description = "Passing score percentage (0–100) — for QUIZ items")
    private Integer passingScorePercentage;

    @Schema(description = "Maximum number of attempts allowed — for QUIZ items")
    private Integer maxAttempts;

    @Min(value = 60, message = "Time limit must be at least 60 seconds")
    @Schema(description = "Time limit in seconds — for QUIZ items. Omit to leave unchanged.")
    private Integer timeLimitSeconds;

    @Schema(description = "Set true to remove the time limit (make quiz unlimited). Ignored if timeLimitSeconds is also set.")
    private boolean clearTimeLimitSeconds = false;

    @Schema(description = "Problem statement — for CODING_TASK items")
    private String problemStatement;

    @Schema(description = "Starter code template — for CODING_TASK items")
    private String starterCode;

    @Schema(description = "Expected output — for CODING_TASK items")
    private String expectedOutput;

    @Schema(description = "Planned release date. NULL leaves it unchanged. Frozen once announced.")
    private OffsetDateTime availableAt;

    @Schema(description = "Set true to clear the scheduled release date. Frozen once announced.")
    private boolean clearAvailableAt = false;

    @Schema(description = "Allow this item to be previewed without enrollment. Effective only for VIDEO and RESOURCE items.")
    private Boolean previewEnabled;

    @Schema(description = "Change content release track. Only DIRECT or SCHEDULED accepted. Only allowed while item is DRAFT.")
    private ContentReleaseTrack contentReleaseTrack;
}
