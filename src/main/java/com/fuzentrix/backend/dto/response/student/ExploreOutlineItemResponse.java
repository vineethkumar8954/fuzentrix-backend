package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ExploreOutlineItemResponse {
    private Long itemId;
    private String title;
    private String itemType;
    private Integer sortOrder;
    private boolean locked;
    private String lockReason;
    private boolean previewEnabled;
    private Long durationSeconds;
    private String resourceType;
}
