package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminAssignableCourseResponse {

    private final UUID courseId;
    private final String title;
    private final String status;
    private final OffsetDateTime updatedAt;
    private final UUID authorId;
    private final String authorEmail;
    private final String authorFullName;
    private final long activeEnrollments;
    private final long completedEnrollments;
    private final long revokedEnrollments;
}
