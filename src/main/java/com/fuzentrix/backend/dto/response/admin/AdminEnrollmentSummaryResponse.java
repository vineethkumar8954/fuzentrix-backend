package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminEnrollmentSummaryResponse {

    private final UUID enrollmentId;
    private final String enrollmentStatus;
    private final String enrollmentType;
    private final OffsetDateTime enrolledAt;
    private final OffsetDateTime completedAt;
    private final Integer completionPercentage;
    private final OffsetDateTime lastAccessedAt;
    private final UUID userId;
    private final String userEmail;
    private final String userFullName;
    private final UUID courseId;
    private final String courseTitle;
    private final String courseStatus;
}
