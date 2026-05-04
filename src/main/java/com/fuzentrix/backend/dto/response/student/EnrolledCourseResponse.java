package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.EnrollmentStatus;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
public class EnrolledCourseResponse {
    private UUID enrollmentId;
    private UUID courseId;
    private String title;
    private String description;
    private String thumbnailUrl;
    private EnrollmentStatus enrollmentStatus;
    private int completionPercentage;
    private int completedItemsCount;
    private int totalItemsCount;
    private OffsetDateTime lastAccessedAt;
}
