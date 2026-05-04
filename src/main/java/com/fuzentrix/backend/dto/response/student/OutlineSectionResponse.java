package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
public class OutlineSectionResponse {
    private Long sectionId;
    private String title;
    private String description;
    private int sortOrder;
    private boolean isLocked;
    private boolean isCompleted;
    private int completedItemsCount;
    private int totalItemsCount;
    private List<OutlineItemResponse> items;
}
