package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseSectionRepository extends JpaRepository<CourseSection, Long> {

    // IDOR prevention — used by ResourceOwnershipValidator
    Optional<CourseSection> findByIdAndCourseIdAndIsDeletedFalse(Long id, UUID courseId);

    List<CourseSection> findByCourseIdAndIsDeletedFalseOrderBySortOrderAsc(UUID courseId);

    // Returns 0 if no sections exist yet (COALESCE handles null from MAX on empty set)
    @Query("SELECT COALESCE(MAX(cs.sortOrder), 0) FROM CourseSection cs WHERE cs.course.id = :courseId AND cs.isDeleted = false")
    int findMaxSortOrderByCourseId(@Param("courseId") UUID courseId);

    // Bulk update — used by APPROVE transition to mark all sections as PUBLISHED
    @Modifying
    @Query("UPDATE CourseSection cs SET cs.status = :status WHERE cs.course.id = :courseId AND cs.isDeleted = false")
    void updateStatusByCourseId(@Param("courseId") UUID courseId, @Param("status") PublishStatus status);

    // Returns [sectionId, totalItemCount, publishedItemCount] for every non-deleted section in the course.
    // Single query replaces the N×2 per-section count calls.
    @Query("SELECT s.id, " +
           "SUM(CASE WHEN i IS NOT NULL AND i.isDeleted = false THEN 1 ELSE 0 END), " +
           "SUM(CASE WHEN i IS NOT NULL AND i.isDeleted = false AND i.status = :published THEN 1 ELSE 0 END) " +
           "FROM CourseSection s LEFT JOIN s.items i " +
           "WHERE s.course.id = :courseId AND s.isDeleted = false " +
           "GROUP BY s.id")
    List<Object[]> countItemsByCourseId(@Param("courseId") UUID courseId,
                                         @Param("published") PublishStatus published);

    List<CourseSection> findByCourseIdAndIsDeletedFalseAndStatusOrderBySortOrderAsc(
            UUID courseId, PublishStatus status);

    @Query("SELECT cs FROM CourseSection cs JOIN FETCH cs.course c JOIN FETCH c.author a LEFT JOIN FETCH a.userProfile up WHERE cs.status = :status AND cs.isDeleted = false")
    List<CourseSection> findAllByStatusWithCourseAndAuthor(@Param("status") PublishStatus status);
}
