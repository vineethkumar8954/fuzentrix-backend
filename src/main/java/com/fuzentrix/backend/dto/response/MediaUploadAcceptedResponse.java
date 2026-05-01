package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
@Schema(description = "Response returned immediately after a single-part upload is accepted")
public class MediaUploadAcceptedResponse {

    @Schema(description = "Public asset UUID — use this to poll for status or link to a course item")
    private UUID publicId;

    @Schema(description = "Original uploaded filename")
    private String originalFilename;

    @Schema(description = "Server-generated S3 key")
    private String s3Key;

    @Schema(description = "Upload status — UPLOADING at this point for images/resources", example = "UPLOADING")
    private String uploadStatus;
}
