package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ResourceType;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
public class ResourceAccessResponse {
    private String resourceUrl;
    private ResourceType resourceType;
    private OffsetDateTime expiresAt;
}
