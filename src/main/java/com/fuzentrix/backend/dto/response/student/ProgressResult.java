package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class ProgressResult {
    private boolean newlyCompletedItem;
    private boolean itemUnlocked;
    private Long newlyUnlockedItemId;
    private int courseCompletionPercentage;
}
