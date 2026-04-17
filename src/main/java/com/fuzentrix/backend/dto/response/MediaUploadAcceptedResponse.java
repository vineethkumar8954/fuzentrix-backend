package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Response returned immediately after upload is accepted for async processing")
public class MediaUploadAcceptedResponse {

    @Schema(description = "Media asset ID — use this to poll for upload status")
    private Long mediaId;

    @Schema(description = "Original uploaded filename")
    private String originalFilename;

    @Schema(description = "Server-generated S3 key")
    private String s3Key;

    @Schema(description = "Upload status — always PROCESSING at this point", example = "PROCESSING")
    private String uploadStatus;
}
