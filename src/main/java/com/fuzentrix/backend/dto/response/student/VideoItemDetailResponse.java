package com.fuzentrix.backend.dto.response.student;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
public class VideoItemDetailResponse extends ItemDetailResponse {
    private Long durationSeconds;
    private Integer resumePositionSeconds;
    private Integer highestWatchedPositionSeconds;
    private Integer watchPercentage;
    private String completionSource;
    private String streamUrl;
    private String refreshUrl;
}
