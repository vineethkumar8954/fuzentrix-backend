package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ItemType;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
public class ReviewListItem {
    private Long reviewId;
    private Long itemId;
    private String itemTitle;
    private ItemType itemType;
    private int rating;
    private String comment;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
