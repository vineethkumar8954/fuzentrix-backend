package com.fuzentrix.backend.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewPendingCourseDto {
    private String courseId;
    private String courseTitle;
    private int pendingCount;
}
