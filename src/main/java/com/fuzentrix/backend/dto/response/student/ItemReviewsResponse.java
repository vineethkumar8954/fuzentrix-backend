package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ItemType;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
public class ItemReviewsResponse {
    private Long itemId;
    private String itemTitle;
    private ItemType itemType;
    private Double averageRating;
    private long totalReviews;
    private Map<Integer, Long> ratingDistribution;
    private List<ReviewListItem> content;
    private Integer page;
    private Integer size;
    private long totalElements;
    private int totalPages;
}
