package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.fuzentrix.backend.enums.EnrollmentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CourseRepository extends JpaRepository<Course, UUID>, JpaSpecificationExecutor<Course> {

    Page<Course> findByAuthorIdAndIsDeletedFalse(UUID authorId, Pageable pageable);

    Optional<Course> findByIdAndIsDeletedFalse(UUID id);

    Page<Course> findByAuthorIdAndStatusAndIsDeletedFalse(
            UUID authorId, PublishStatus status, Pageable pageable);

    // Course outline: sections + item counts in one query.
    // Returns Object[] rows: [section_id, section_title, sort_order, section_status, item_count, published_count]
    @Query(nativeQuery = true, value = """
        SELECT cs.id as section_id, cs.title as section_title, cs.sort_order, cs.status as section_status,
               COUNT(si.id) as item_count,
               COUNT(si.id) FILTER (WHERE si.status = 'PUBLISHED') as published_count
        FROM course_sections cs
        LEFT JOIN section_items si ON si.section_id = cs.id AND si.is_deleted = false
        WHERE cs.course_id = :courseId AND cs.is_deleted = false
        GROUP BY cs.id
        ORDER BY cs.sort_order
        """)
    List<Object[]> findCourseOutline(@Param("courseId") UUID courseId);

    @Query(value = """
            SELECT c FROM Course c
            JOIN FETCH c.author a
            LEFT JOIN FETCH a.userProfile up
            WHERE (:search IS NULL OR LOWER(c.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
              AND (:status IS NULL OR c.status = :status)
              AND (:authorId IS NULL OR a.id = :authorId)
              AND (:includeDeleted = TRUE OR c.isDeleted = FALSE)
            """,
            countQuery = """
            SELECT COUNT(c) FROM Course c
            JOIN c.author a
            WHERE (:search IS NULL OR LOWER(c.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
              AND (:status IS NULL OR c.status = :status)
              AND (:authorId IS NULL OR a.id = :authorId)
              AND (:includeDeleted = TRUE OR c.isDeleted = FALSE)
            """)
    Page<Course> findAdminCourseList(
            @Param("search") String search,
            @Param("status") PublishStatus status,
            @Param("authorId") UUID authorId,
            @Param("includeDeleted") boolean includeDeleted,
            Pageable pageable);

    @Query("""
            SELECT c FROM Course c
            JOIN FETCH c.author a
            LEFT JOIN FETCH a.userProfile up
            WHERE c.id = :courseId
            """)
    Optional<Course> findByIdWithAuthor(@Param("courseId") UUID courseId);

    /**
     * Returns published, non-deleted courses that the given user is NOT actively enrolled in
     * (ACTIVE or COMPLETED enrollment excludes them; REVOKED or no enrollment keeps them visible).
     * Used for the student explore catalog.
     */
    @Query(value = """
            SELECT c FROM Course c
            JOIN FETCH c.author a
            LEFT JOIN FETCH a.userProfile up
            WHERE c.status = :published
              AND c.isDeleted = false
              AND (:search IS NULL OR LOWER(c.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
              AND NOT EXISTS (
                SELECT 1 FROM Enrollment e
                WHERE e.course.id = c.id
                  AND e.user.id = :userId
                  AND e.status IN :activeStatuses
              )
            """,
            countQuery = """
            SELECT COUNT(c) FROM Course c
            WHERE c.status = :published
              AND c.isDeleted = false
              AND (:search IS NULL OR LOWER(c.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
              AND NOT EXISTS (
                SELECT 1 FROM Enrollment e
                WHERE e.course.id = c.id
                  AND e.user.id = :userId
                  AND e.status IN :activeStatuses
              )
            """)
    Page<Course> findPublishedCoursesNotEnrolledByUser(
            @Param("userId") UUID userId,
            @Param("published") PublishStatus published,
            @Param("search") String search,
            @Param("activeStatuses") List<com.fuzentrix.backend.enums.EnrollmentStatus> activeStatuses,
            Pageable pageable);

    @Query(nativeQuery = true,
        value = """
            SELECT c.* FROM courses c
            WHERE c.author_id = :authorId
              AND c.is_deleted = false
              AND c.search_vector @@ to_tsquery('english',
                  regexp_replace(trim(:query), '\\s+', ':* & ', 'g') || ':*')
            ORDER BY ts_rank(c.search_vector, to_tsquery('english',
                  regexp_replace(trim(:query), '\\s+', ':* & ', 'g') || ':*')) DESC
            """,
        countQuery = """
            SELECT COUNT(*) FROM courses c
            WHERE c.author_id = :authorId
              AND c.is_deleted = false
              AND c.search_vector @@ to_tsquery('english',
                  regexp_replace(trim(:query), '\\s+', ':* & ', 'g') || ':*')
            """)
    Page<Course> searchInstructorCourses(
            @Param("authorId") UUID authorId,
            @Param("query") String query,
            Pageable pageable);
}
