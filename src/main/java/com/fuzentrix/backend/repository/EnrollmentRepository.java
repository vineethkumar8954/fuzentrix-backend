package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {

    Optional<Enrollment> findByUserIdAndCourseId(UUID userId, UUID courseId);

    @Query("""
        SELECT e FROM Enrollment e
        JOIN FETCH e.course c
        WHERE e.user.id = :userId
          AND e.status <> :revoked
          AND c.status = :published
          AND c.isDeleted = false
        """)
    Page<Enrollment> findActiveEnrollmentsWithCourse(
            @Param("userId") UUID userId,
            @Param("revoked") EnrollmentStatus revoked,
            @Param("published") PublishStatus published,
            Pageable pageable);

    @Query(nativeQuery = true, value = """
        SELECT e.* FROM enrollments e
        JOIN courses c ON c.id = e.course_id
        WHERE e.user_id = :userId
          AND e.status <> 'REVOKED'
          AND c.status = 'PUBLISHED'
          AND c.is_deleted = false
          AND c.title ILIKE '%' || :search || '%'
        ORDER BY e.enrolled_at DESC
        LIMIT 50
        """)
    List<Enrollment> searchActiveEnrollments(
            @Param("userId") UUID userId, @Param("search") String search);

    @Modifying
    @Query("""
        UPDATE Enrollment e SET e.status = :active
        WHERE e.course.id = :courseId
          AND e.status = :completed
        """)
    int resetCompletedEnrollments(
            @Param("courseId") UUID courseId,
            @Param("active") EnrollmentStatus active,
            @Param("completed") EnrollmentStatus completed);
}
