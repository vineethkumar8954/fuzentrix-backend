package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ExploreOutlineSectionResponse {
    private Long sectionId;
    private String title;
    private String description;
    private Integer sortOrder;
    private List<ExploreOutlineItemResponse> items;
}
