package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
public class CourseOutlineResponse {
    private UUID courseId;
    private String title;
    private String description;
    private String thumbnailUrl;
    private EnrollmentStatus enrollmentStatus;
    private int completionPercentage;
    private int completedItemsCount;
    private int totalItemsCount;
    private CourseUnlockStrategy unlockStrategy;
    private Long nextItemId;
    private List<OutlineSectionResponse> sections;
}
