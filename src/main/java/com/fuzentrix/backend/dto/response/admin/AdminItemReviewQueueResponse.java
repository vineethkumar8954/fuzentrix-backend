package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminItemReviewQueueResponse {

    private final Long itemId;
    private final Long sectionId;
    private final String itemTitle;
    private final String itemType;
    private final UUID courseId;
    private final String courseTitle;
    private final UUID authorId;
    private final String authorEmail;
    private final String authorFullName;
    private final OffsetDateTime updatedAt;
    private final String contentReleaseTrack;
    private final OffsetDateTime availableAt;
    private final Boolean previewEnabled;
}
