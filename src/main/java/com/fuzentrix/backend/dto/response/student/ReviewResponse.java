package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
public class ReviewResponse {
    private Long reviewId;
    private Long itemId;
    private int rating;
    private String comment;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
