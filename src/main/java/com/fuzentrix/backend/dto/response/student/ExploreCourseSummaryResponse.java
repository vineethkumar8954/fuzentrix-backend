package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class ExploreCourseSummaryResponse {
    private UUID courseId;
    private String title;
    private String description;
    private String thumbnailUrl;
    private String authorName;
    private long totalItemsCount;
    private long previewItemsCount;
}
