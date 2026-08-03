package com.fuzentrix.backend.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CourseItemStatsDto {
    private String courseId;
    private int publishedCount;
    private int inReviewCount;
    private int needsRevisionCount;
    private int draftCount;
}
