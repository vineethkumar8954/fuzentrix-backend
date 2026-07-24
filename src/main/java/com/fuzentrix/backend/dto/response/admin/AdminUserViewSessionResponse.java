package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class AdminUserViewSessionResponse {

    private final UUID actorUserId;
    private final UUID targetUserId;
    private final String targetEmail;
    private final String targetRole;
    private final String purpose;
    private final long expiresInMs;
}
