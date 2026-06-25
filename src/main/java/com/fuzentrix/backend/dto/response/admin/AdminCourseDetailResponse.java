package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminCourseDetailResponse {

    private final UUID courseId;
    private final String title;
    private final String description;
    private final String status;
    private final String thumbnailImgKey;
    private final String unlockStrategy;
    private final boolean isDeleted;
    private final OffsetDateTime deletedAt;
    private final UUID deletedBy;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
    private final UUID authorId;
    private final String authorEmail;
    private final String authorFullName;
    private final String authorHeadline;
    private final List<SectionOutline> sections;
    private final long activeEnrollments;
    private final long completedEnrollments;
    private final long revokedEnrollments;

    @Getter
    @Builder
    public static class SectionOutline {
        private final Long sectionId;
        private final String title;
        private final int sortOrder;
        private final String status;
        private final long itemCount;
        private final long publishedItemCount;
        private final List<SectionItemOutline> items;
    }

    @Getter
    @Builder
    public static class SectionItemOutline {
        private final Long itemId;
        private final String title;
        private final String type;
        private final String status;
        private final Integer sortOrder;
        private final String contentReleaseTrack;
        private final OffsetDateTime availableAt;
    }
}
