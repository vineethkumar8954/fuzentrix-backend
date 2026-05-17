package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SectionItemRepository extends JpaRepository<SectionItem, Long> {

    // IDOR prevention — traverses section.course.id via JPA property navigation
    Optional<SectionItem> findByIdAndSectionCourseIdAndIsDeletedFalse(Long id, UUID courseId);

    List<SectionItem> findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(Long sectionId);

    @Query("SELECT COALESCE(MAX(si.sortOrder), 0) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false")
    int findMaxSortOrderBySectionId(@Param("sectionId") Long sectionId);

    // Bulk update — used by APPROVE transition to mark all items as PUBLISHED
    @Modifying
    @Query("UPDATE SectionItem si SET si.status = :status WHERE si.section.course.id = :courseId AND si.isDeleted = false")
    void updateStatusByCourseId(@Param("courseId") UUID courseId, @Param("status") PublishStatus status);

    @Query("SELECT COUNT(si) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false")
    long countNonDeletedBySectionId(@Param("sectionId") Long sectionId);

    @Query("SELECT COUNT(si) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false AND si.status = :status")
    long countNonDeletedBySectionIdAndStatus(@Param("sectionId") Long sectionId, @Param("status") PublishStatus status);

    @Modifying
    @Query("UPDATE SectionItem si SET si.isDeleted = true, si.sortOrder = null, si.deletedAt = :now, si.deletedBy = :userId " +
           "WHERE si.section.id = :sectionId AND si.isDeleted = false")
    void softDeleteBySectionId(@Param("sectionId") Long sectionId,
                                @Param("now") OffsetDateTime now,
                                @Param("userId") UUID userId);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status = :published
        ORDER BY cs.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findPublishedItemsForCourse(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published);

    @Query("""
        SELECT COUNT(si) FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status = :published
          AND si.itemType <> :codingTask
        """)
    int countTotalCompletableItems(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published,
            @Param("codingTask") ItemType codingTask);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN FETCH si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status = :published
        ORDER BY cs.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findPublishedItemsWithSectionForCourse(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published);
}
