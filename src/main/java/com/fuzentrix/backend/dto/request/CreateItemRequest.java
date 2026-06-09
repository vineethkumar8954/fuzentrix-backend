package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.ItemType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Schema(description = "Request body for creating a section item. Set only the fields relevant to the itemType.")
public class CreateItemRequest {

    @NotBlank(message = "Title is required")
    @Size(max = 255)
    @Schema(description = "Item title", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @NotNull(message = "itemType is required")
    @Schema(description = "Item type", requiredMode = Schema.RequiredMode.REQUIRED)
    private ItemType itemType;

    @Schema(description = "Release track. DIRECT (default) = content-first path; SCHEDULED = announce-first path.",
            example = "DIRECT", allowableValues = {"DIRECT", "SCHEDULED"})
    private ContentReleaseTrack contentReleaseTrack;

    @Schema(description = "Planned release date. NULL means immediately on publish.")
    private java.time.OffsetDateTime availableAt;

    @Schema(description = "Media asset public UUID — required for VIDEO; optional for RESOURCE (media file)")
    private UUID mediaAssetPublicId;

    @Schema(description = "External URL — for RESOURCE LINK type")
    private String fileUrl;

    @Schema(description = "Resource type string (PDF, LINK, DOCUMENT, ARCHIVE) — for RESOURCE items")
    private String resourceType;

    @Schema(description = "Passing score percentage (0–100) — for QUIZ items")
    private Integer passingScorePercentage;

    @Schema(description = "Maximum number of attempts allowed — for QUIZ items")
    private Integer maxAttempts;

    @Min(value = 60, message = "Time limit must be at least 60 seconds")
    @Schema(description = "Time limit in seconds — for QUIZ items. Omit or set null for unlimited.")
    private Integer timeLimitSeconds;

    @Schema(description = "Problem statement — for CODING_TASK items")
    private String problemStatement;

    @Schema(description = "Starter code template — for CODING_TASK items")
    private String starterCode;

    @Schema(description = "Expected output — for CODING_TASK items")
    private String expectedOutput;
}
