package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminCourseSummaryResponse {

    private final UUID courseId;
    private final String title;
    private final String status;
    private final boolean isDeleted;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
    private final UUID authorId;
    private final String authorEmail;
    private final String authorFullName;
    private final String thumbnailImgKey;
}
