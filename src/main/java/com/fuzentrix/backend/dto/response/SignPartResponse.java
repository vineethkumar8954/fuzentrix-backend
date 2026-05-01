package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class SignPartResponse {
    String url;
    long expiresInSeconds;
}
