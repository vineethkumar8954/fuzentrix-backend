package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
@Schema(description = "Media asset details")
public class MediaAssetResponse {

    @Schema(description = "Public asset UUID — use this for all subsequent API calls")
    private UUID publicId;

    @Schema(description = "Original uploaded filename")
    private String originalFilename;

    @Schema(description = "MIME type")
    private String mimeType;

    @Schema(description = "File size in bytes")
    private Long fileSizeBytes;

    @Schema(description = "Video duration in seconds — populated after transcoding completes")
    private Integer durationSeconds;

    @Schema(description = "Upload status: UPLOADING | UPLOADED | PROCESSING | READY | FAILED",
            example = "READY")
    private String uploadStatus;

    @Schema(description = "Failure reason — non-null only when status is FAILED")
    private String failureReason;

    @Schema(description = "Timestamp when the asset record was created")
    private OffsetDateTime createdAt;

    @Schema(description = "S3 key for streaming — pass as fileKey to GET /api/v1/media/stream-url. Null for video assets (use stream-url endpoint instead)")
    private String s3Key;
}
