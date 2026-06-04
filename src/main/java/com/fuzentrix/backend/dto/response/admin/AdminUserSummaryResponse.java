package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminUserSummaryResponse {

    private final UUID userId;
    private final String publicUserId;
    private final String email;
    private final String fullName;
    private final String mobileNumber;
    private final String headline;
    private final String avatarImgKey;
    private final List<String> roles;
    private final Boolean isActive;
    private final OffsetDateTime createdAt;
}
