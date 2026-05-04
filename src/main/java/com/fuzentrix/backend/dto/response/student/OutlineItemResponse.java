package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.ResourceType;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class OutlineItemResponse {
    private Long itemId;
    private String title;
    private ItemType itemType;
    private int sortOrder;
    private boolean isCompleted;
    private boolean isLocked;

    // VIDEO only
    private Integer resumePositionSeconds;
    private Long durationSeconds;       // Long matches VideoContent.durationSeconds

    // RESOURCE only
    private ResourceType resourceType;
}
