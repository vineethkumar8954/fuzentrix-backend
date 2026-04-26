package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Value;

import java.util.UUID;

@Value
@Builder
public class ProcessResponse {
    UUID publicId;
    String status;
}
