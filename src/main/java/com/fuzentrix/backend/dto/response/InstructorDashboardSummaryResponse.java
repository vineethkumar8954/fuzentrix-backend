package com.fuzentrix.backend.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstructorDashboardSummaryResponse {
    private List<AttentionItemDto> attentionItems;
    private List<ReviewPendingCourseDto> reviewPendingCourses;
    private List<CourseItemStatsDto> courseItemStats;
}
