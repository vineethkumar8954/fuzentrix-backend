package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.EnrollmentType;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID>, JpaSpecificationExecutor<Enrollment> {

    Optional<Enrollment> findByUserIdAndCourseId(UUID userId, UUID courseId);

    long countByUserId(UUID userId);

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

    @Modifying
    @Query("""
        UPDATE Enrollment e SET e.status = :revoked
        WHERE e.course.id = :courseId
          AND e.status = :active
        """)
    int revokeAllActiveForCourse(
            @Param("courseId") UUID courseId,
            @Param("active") EnrollmentStatus active,
            @Param("revoked") EnrollmentStatus revoked);

    @Query(value = """
        SELECT
            COALESCE(SUM(CASE WHEN status = 'ACTIVE'    THEN 1 ELSE 0 END), 0),
            COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0),
            COALESCE(SUM(CASE WHEN status = 'REVOKED'   THEN 1 ELSE 0 END), 0)
        FROM enrollments
        WHERE course_id = :courseId
        """, nativeQuery = true)
    List<Object[]> countEnrollmentStatusByCourseId(@Param("courseId") UUID courseId);

    @Query(value = """
        SELECT e FROM Enrollment e
        JOIN FETCH e.user u
        JOIN FETCH e.course c
        LEFT JOIN FETCH u.userProfile up
        WHERE (:userId IS NULL OR u.id = :userId)
          AND (:courseId IS NULL OR c.id = :courseId)
          AND (:status IS NULL OR e.status = :status)
          AND (:type IS NULL OR e.type = :type)
        """,
        countQuery = """
        SELECT COUNT(e) FROM Enrollment e
        JOIN e.user u
        JOIN e.course c
        WHERE (:userId IS NULL OR u.id = :userId)
          AND (:courseId IS NULL OR c.id = :courseId)
          AND (:status IS NULL OR e.status = :status)
          AND (:type IS NULL OR e.type = :type)
        """)
    Page<Enrollment> findAdminEnrollmentList(
            @Param("userId") UUID userId,
            @Param("courseId") UUID courseId,
            @Param("status") EnrollmentStatus status,
            @Param("type") EnrollmentType type,
            Pageable pageable);

    @Query("""
        SELECT e FROM Enrollment e
        JOIN FETCH e.user u
        JOIN FETCH e.course c
        LEFT JOIN FETCH u.userProfile up
        WHERE e.id = :enrollmentId
        """)
    java.util.Optional<Enrollment> findByIdWithJoins(@Param("enrollmentId") UUID enrollmentId);

    @Query("SELECT e FROM Enrollment e JOIN FETCH e.user u WHERE e.course.id = :courseId AND u.id IN :userIds")
    List<Enrollment> findByCourseIdAndUserIdIn(
            @Param("courseId") UUID courseId,
            @Param("userIds") List<UUID> userIds);
}
