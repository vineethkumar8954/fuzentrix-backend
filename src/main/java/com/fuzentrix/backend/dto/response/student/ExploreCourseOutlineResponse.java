package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class ExploreCourseOutlineResponse {
    private UUID courseId;
    private String title;
    private String description;
    private String thumbnailUrl;
    private String unlockStrategy;
    private List<ExploreOutlineSectionResponse> sections;
}
