package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
public class AdminSectionDeletionQueueResponse {
    private Long sectionId;
    private String sectionTitle;
    private UUID courseId;
    private String courseTitle;
    private String authorFullName;
    private OffsetDateTime updatedAt;
}
