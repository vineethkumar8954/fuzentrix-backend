package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
@Schema(description = "Signed CDN URL for HLS video streaming")
public class StreamUrlResponse {

    @Schema(description = "Full manifest URL including CDN domain and path")
    String manifestUrl;

    @Schema(description = "HMAC-SHA256 signed token — append as ?token=... to all manifest and segment requests")
    String token;

    @Schema(description = "Unix epoch timestamp when the token expires")
    long expiry;
}
