package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class VideoProgressResponse {
    private Long itemId;
    private String status;
    private int resumePositionSeconds;
    private int watchPercentage;
    private int courseCompletionPercentage;
    private boolean newlyCompletedItem;
    private boolean itemUnlocked;
    private Long newlyUnlockedItemId;
}
