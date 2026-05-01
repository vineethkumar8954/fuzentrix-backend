package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Response after a synchronous quiz image upload")
public class QuizImageUploadResponse {

    @Schema(description = "Server-generated S3 key — pass this as attachedImageS3Key in question/option requests")
    private String s3Key;
}
