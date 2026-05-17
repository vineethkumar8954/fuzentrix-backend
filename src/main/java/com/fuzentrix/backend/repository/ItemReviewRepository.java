package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.ItemReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ItemReviewRepository extends JpaRepository<ItemReview, Long> {

    Optional<ItemReview> findByItemIdAndStudentId(Long itemId, UUID studentId);

    @Query("""
        SELECT r FROM ItemReview r
        JOIN FETCH r.item i
        WHERE i.section.course.id = :courseId
          AND (:itemId IS NULL OR i.id = :itemId)
          AND (:rating IS NULL OR r.rating = :rating)
        ORDER BY r.createdAt DESC
        """)
    Page<ItemReview> findByCourseId(
            @Param("courseId") UUID courseId,
            @Param("itemId") Long itemId,
            @Param("rating") Short rating,
            Pageable pageable);

    Page<ItemReview> findByItemId(Long itemId, Pageable pageable);

    @Query("""
        SELECT AVG(r.rating) FROM ItemReview r
        JOIN r.item i
        WHERE i.section.course.id = :courseId
          AND (:itemId IS NULL OR i.id = :itemId)
        """)
    Double findAverageRatingByCourseId(
            @Param("courseId") UUID courseId,
            @Param("itemId") Long itemId);

    @Query("""
        SELECT COUNT(r) FROM ItemReview r
        JOIN r.item i
        WHERE i.section.course.id = :courseId
          AND (:itemId IS NULL OR i.id = :itemId)
        """)
    long countByCourseId(
            @Param("courseId") UUID courseId,
            @Param("itemId") Long itemId);

    @Query(nativeQuery = true, value = """
        SELECT r.rating, COUNT(*) as cnt
        FROM item_reviews r
        JOIN section_items si ON si.id = r.item_id
        JOIN course_sections cs ON cs.id = si.section_id
        WHERE cs.course_id = :courseId
          AND (:itemId IS NULL OR r.item_id = :itemId)
        GROUP BY r.rating
        ORDER BY r.rating
        """)
    List<Object[]> findRatingDistribution(
            @Param("courseId") UUID courseId,
            @Param("itemId") Long itemId);
}
