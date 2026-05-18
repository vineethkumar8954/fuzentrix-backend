package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminSessionResponse {
    private final UUID sessionId;
    private final UUID userId;
    private final String deviceInfo;
    private final String ipAddress;
    private final Boolean isRevoked;
    private final OffsetDateTime expiresAt;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
    private final boolean isExpired;
    private final boolean isActive;
}
