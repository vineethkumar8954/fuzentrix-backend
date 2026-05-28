package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminEnrollUsersResponse {

    private final int enrolled;
    private final int reactivated;
    private final int skipped;
    private final List<EnrollError> errors;

    @Getter
    @Builder
    public static class EnrollError {
        private final UUID userId;
        private final String reason;
    }
}
