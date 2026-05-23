package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class AdminReviewHistoryItemResponse {

    private final Long reviewLogId;
    private final UUID reviewerId;
    private final String reviewerEmail;
    private final String previousStatus;
    private final String newStatus;
    private final String feedbackComments;
    private final OffsetDateTime createdAt;
    // Populated for item-level reviews, null for course-level
    private final Long itemId;
    private final String itemTitle;
}
