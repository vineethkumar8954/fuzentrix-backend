package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminEnrollmentDetailResponse {

    private final UUID enrollmentId;
    private final String status;
    private final String type;
    private final OffsetDateTime enrolledAt;
    private final UUID enrolledBy;
    private final Integer completionPercentage;
    private final Integer completedItemsCount;
    private final int totalCompletableItems;
    private final OffsetDateTime completedAt;
    private final OffsetDateTime lastAccessedAt;
    private final OffsetDateTime progressRecalculatedAt;
    private final UUID userId;
    private final String userEmail;
    private final String userFullName;
    private final UUID courseId;
    private final String courseTitle;
}
