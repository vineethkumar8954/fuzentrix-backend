package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
public class CourseReviewsResponse {
    private Double averageRating;
    private long totalReviews;
    private Map<Integer, Long> ratingDistribution;
    private List<ReviewListItem> content;
    private Integer page;
    private Integer size;
    private long totalElements;
    private int totalPages;
}
