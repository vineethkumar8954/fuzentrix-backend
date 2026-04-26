package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Value;

import java.util.UUID;

@Value
@Builder
public class InitiateUploadResponse {
    UUID publicId;
    String uploadId;
    String s3Key;
    int totalParts;
}
