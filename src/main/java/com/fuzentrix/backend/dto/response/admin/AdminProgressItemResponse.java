package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;

@Getter
@Builder
public class AdminProgressItemResponse {

    private final Long itemId;
    private final String itemTitle;
    private final String itemType;
    private final String progressStatus;
    private final String completionSource;
    private final Integer watchedSecondsTotal;
    private final OffsetDateTime startedAt;
    private final OffsetDateTime completedAt;
}
