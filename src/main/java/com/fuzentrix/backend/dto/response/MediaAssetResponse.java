package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Media asset details")
public class MediaAssetResponse {

    @Schema(description = "Media asset ID")
    private Long mediaId;

    @Schema(description = "Original uploaded filename")
    private String originalFilename;

    @Schema(description = "S3 key for the stored file")
    private String s3Key;

    @Schema(description = "MIME type (set after upload completes)")
    private String mimeType;

    @Schema(description = "File size in bytes (set after upload completes)")
    private Long fileSizeBytes;

    @Schema(description = "Video duration in seconds (if applicable)")
    private Integer durationSeconds;

    @Schema(description = "Upload status: PROCESSING, SUCCESS, or FAILED", example = "SUCCESS")
    private String uploadStatus;

    // failureReason intentionally omitted — may contain internal infrastructure details
}
