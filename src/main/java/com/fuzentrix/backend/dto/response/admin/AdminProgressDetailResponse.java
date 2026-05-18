package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminProgressDetailResponse {

    private final UUID enrollmentId;
    private final String enrollmentStatus;
    private final Integer completionPercentage;
    private final Integer completedItemsCount;
    private final int totalCompletableItems;
    private final OffsetDateTime completedAt;
    private final List<AdminProgressItemResponse> items;
}
