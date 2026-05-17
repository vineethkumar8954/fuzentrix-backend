package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.request.student.SubmitReviewRequest;
import com.fuzentrix.backend.dto.response.student.*;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.*;
import com.fuzentrix.backend.exception.*;
import com.fuzentrix.backend.repository.*;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ItemReviewService {

    private final ItemReviewRepository reviewRepository;
    private final SectionItemRepository itemRepository;
    private final StudentProgressRepository progressRepository;
    private final StudentQuizAttemptRepository attemptRepository;
    private final CourseAuthorizationHelper courseAuthHelper;
    private final StudentItemService itemService;

    @Transactional
    public Map.Entry<ReviewResponse, HttpStatus> upsertReview(
            UUID courseId, Long itemId, UUID userId, SubmitReviewRequest req) {

        Enrollment enrollment = itemService.requireActiveEnrollment(userId, courseId);
        SectionItem item = requirePublishedItem(itemId, courseId);

        checkReviewEligibility(enrollment, item);

        Optional<ItemReview> existing = reviewRepository.findByItemIdAndStudentId(itemId, userId);
        boolean isNew = existing.isEmpty();
        ItemReview review;

        if (isNew) {
            User student = enrollment.getUser();
            review = ItemReview.builder()
                    .item(item)
                    .enrollment(enrollment)
                    .student(student)
                    .rating(req.getRating().shortValue())
                    .comment(req.getComment())
                    .createdAt(OffsetDateTime.now())
                    .updatedAt(OffsetDateTime.now())
                    .build();
        } else {
            review = existing.get();
            review.setRating(req.getRating().shortValue());
            review.setComment(req.getComment());
            review.setUpdatedAt(OffsetDateTime.now());
        }

        reviewRepository.save(review);

        HttpStatus status = isNew ? HttpStatus.CREATED : HttpStatus.OK;
        return Map.entry(toReviewResponse(review), status);
    }

    @Transactional(readOnly = true)
    public ReviewResponse getOwnReview(UUID courseId, Long itemId, UUID userId) {
        itemService.requireActiveEnrollment(userId, courseId);
        requirePublishedItem(itemId, courseId);

        return reviewRepository.findByItemIdAndStudentId(itemId, userId)
                .map(this::toReviewResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
    }

    @Transactional
    public void deleteOwnReview(UUID courseId, Long itemId, UUID userId) {
        itemService.requireActiveEnrollment(userId, courseId);
        requirePublishedItem(itemId, courseId);

        ItemReview review = reviewRepository.findByItemIdAndStudentId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));

        reviewRepository.delete(review);
    }

    @Transactional(readOnly = true)
    public CourseReviewsResponse getCourseReviews(
            UUID courseId, Long itemId, Short rating, Pageable pageable, UUID instructorId) {

        requireInstructorCourseAccess(courseId, instructorId);

        Page<ItemReview> page = reviewRepository.findByCourseId(courseId, itemId, rating, pageable);
        Double avg = reviewRepository.findAverageRatingByCourseId(courseId, itemId);
        long total = reviewRepository.countByCourseId(courseId, itemId);
        Map<Integer, Long> distribution = buildDistribution(reviewRepository.findRatingDistribution(courseId, itemId));

        List<ReviewListItem> content = page.getContent().stream()
                .map(r -> ReviewListItem.builder()
                        .reviewId(r.getId())
                        .itemId(r.getItem().getId())
                        .itemTitle(r.getItem().getTitle())
                        .itemType(r.getItem().getItemType())
                        .rating(r.getRating())
                        .comment(r.getComment())
                        .createdAt(r.getCreatedAt())
                        .updatedAt(r.getUpdatedAt())
                        .build())
                .collect(Collectors.toList());

        return CourseReviewsResponse.builder()
                .averageRating(avg)
                .totalReviews(total)
                .ratingDistribution(distribution)
                .content(content)
                .page(pageable.isPaged() ? pageable.getPageNumber() : null)
                .size(pageable.isPaged() ? pageable.getPageSize() : null)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public ItemReviewsResponse getItemReviews(
            UUID courseId, Long itemId, Pageable pageable, UUID instructorId) {

        requireInstructorCourseAccess(courseId, instructorId);

        SectionItem item = itemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        Page<ItemReview> page = reviewRepository.findByItemId(itemId, pageable);
        Double avg = reviewRepository.findAverageRatingByCourseId(courseId, itemId);
        long total = reviewRepository.countByCourseId(courseId, itemId);
        Map<Integer, Long> distribution = buildDistribution(reviewRepository.findRatingDistribution(courseId, itemId));

        List<ReviewListItem> content = page.getContent().stream()
                .map(r -> ReviewListItem.builder()
                        .reviewId(r.getId())
                        .rating(r.getRating())
                        .comment(r.getComment())
                        .createdAt(r.getCreatedAt())
                        .updatedAt(r.getUpdatedAt())
                        .build())
                .collect(Collectors.toList());

        return ItemReviewsResponse.builder()
                .itemId(item.getId())
                .itemTitle(item.getTitle())
                .itemType(item.getItemType())
                .averageRating(avg)
                .totalReviews(total)
                .ratingDistribution(distribution)
                .content(content)
                .page(pageable.isPaged() ? pageable.getPageNumber() : null)
                .size(pageable.isPaged() ? pageable.getPageSize() : null)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }

    private void checkReviewEligibility(Enrollment enrollment, SectionItem item) {
        switch (item.getItemType()) {
            case VIDEO, RESOURCE -> {
                StudentProgress progress = progressRepository
                        .findByEnrollmentIdAndItemId(enrollment.getId(), item.getId())
                        .orElseThrow(() -> new UnauthorizedException("Must complete the item before reviewing"));
                if (progress.getStatus() != ProgressStatus.COMPLETED) {
                    throw new UnauthorizedException("Must complete the item before reviewing");
                }
            }
            case QUIZ -> {
                StudentProgress progress = progressRepository
                        .findByEnrollmentIdAndItemId(enrollment.getId(), item.getId())
                        .orElseThrow(() -> new UnauthorizedException("Must attempt the quiz before reviewing"));
                boolean hasSubmitted = !attemptRepository
                        .findSubmittedByProgressId(progress.getId())
                        .isEmpty();
                if (!hasSubmitted) {
                    throw new UnauthorizedException("Must submit at least one quiz attempt before reviewing");
                }
            }
            case CODING_TASK ->
                throw new UnauthorizedException("Reviews are not supported for coding tasks");
        }
    }

    private SectionItem requirePublishedItem(Long itemId, UUID courseId) {
        SectionItem item = itemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));
        if (item.getStatus() != PublishStatus.PUBLISHED) {
            throw new ResourceNotFoundException("Item not found");
        }
        return item;
    }

    private void requireInstructorCourseAccess(UUID courseId, UUID instructorId) {
        courseAuthHelper.loadAndAuthorize(courseId, instructorId);
    }

    private ReviewResponse toReviewResponse(ItemReview review) {
        return ReviewResponse.builder()
                .reviewId(review.getId())
                .itemId(review.getItem().getId())
                .rating(review.getRating())
                .comment(review.getComment())
                .createdAt(review.getCreatedAt())
                .updatedAt(review.getUpdatedAt())
                .build();
    }

    private Map<Integer, Long> buildDistribution(List<Object[]> rows) {
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int i = 1; i <= 5; i++) dist.put(i, 0L);
        for (Object[] row : rows) {
            int rating = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            dist.put(rating, count);
        }
        return dist;
    }
}
