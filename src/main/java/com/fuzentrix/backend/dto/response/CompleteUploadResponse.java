package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Value;

import java.util.UUID;

@Value
@Builder
public class CompleteUploadResponse {
    UUID publicId;
    String status;
}
