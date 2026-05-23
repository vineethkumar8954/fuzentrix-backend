package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminUserPermissionsResponse {

    private final UUID userId;
    private final List<String> rolePermissions;
    private final List<String> effectivePermissions;
    private final List<OverrideDto> overrides;

    @Getter
    @Builder
    public static class OverrideDto {
        private final String permissionName;
        private final boolean isGranted;
    }
}
