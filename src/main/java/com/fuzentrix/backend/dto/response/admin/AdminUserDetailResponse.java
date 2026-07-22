package com.fuzentrix.backend.dto.response.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminUserDetailResponse {

    private final UUID userId;
    private final String publicUserId;
    private final String email;
    private final Boolean isActive;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
    // Profile fields
    private final String fullName;
    private final String headline;
    private final String bio;
    private final String mobileNumber;
    private final String avatarImgKey;
    // Auth summary
    private final List<String> roles;
    private final List<String> rolePermissions;
    private final List<String> effectivePermissions;
    private final List<PermissionOverrideDto> permissionOverrides;
    private final long enrollmentCount;
    private final long activeSessionCount;

    @Getter
    @Builder
    public static class PermissionOverrideDto {
        private final String permissionName;
        @JsonProperty("isGranted")
        private final boolean isGranted;
    }
}
