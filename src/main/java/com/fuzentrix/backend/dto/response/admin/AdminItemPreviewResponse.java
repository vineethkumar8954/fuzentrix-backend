package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminItemPreviewResponse {

    private final Long itemId;
    private final String title;
    private final String itemType;
    private final String status;
    private final Integer sortOrder;
    private final String contentReleaseTrack;
    private final OffsetDateTime availableAt;
    private final Boolean previewEnabled;
    private final VideoPreview video;
    private final ResourcePreview resource;
    private final QuizPreview quiz;
    private final CodingTaskPreview codingTask;

    @Getter
    @Builder
    public static class VideoPreview {
        private final Long durationSeconds;
        private final UUID mediaAssetPublicId;
        private final String manifestUrl;
        private final String token;
        private final Long expiry;
    }

    @Getter
    @Builder
    public static class ResourcePreview {
        private final String resourceType;
        private final String resourceUrl;
        private final OffsetDateTime expiresAt;
    }

    @Getter
    @Builder
    public static class QuizPreview {
        private final Integer passingScorePercentage;
        private final Integer maxAttempts;
        private final Integer timeLimitSeconds;
        private final List<QuizQuestionPreview> questions;
    }

    @Getter
    @Builder
    public static class QuizQuestionPreview {
        private final Long id;
        private final String questionText;
        private final String questionType;
        private final int points;
        private final Integer sortOrder;
        private final String attachedImageUrl;
        private final List<QuizOptionPreview> options;
    }

    @Getter
    @Builder
    public static class QuizOptionPreview {
        private final Long id;
        private final String optionText;
        private final Boolean isCorrect;
        private final String explanation;
        private final String attachedImageUrl;
    }

    @Getter
    @Builder
    public static class CodingTaskPreview {
        private final String problemStatement;
        private final String starterCode;
        private final String expectedOutput;
    }
}
