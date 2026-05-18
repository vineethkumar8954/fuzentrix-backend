package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.StudentQuizAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentQuizAttemptRepository extends JpaRepository<StudentQuizAttempt, Long> {

    @Query("""
        SELECT a FROM StudentQuizAttempt a
        WHERE a.progress.id = :progressId
          AND a.submittedAt IS NOT NULL
        ORDER BY a.startedAt ASC
        """)
    List<StudentQuizAttempt> findSubmittedByProgressId(@Param("progressId") Long progressId);

    @Query("""
        SELECT a FROM StudentQuizAttempt a
        WHERE a.progress.id = :progressId
          AND a.submittedAt IS NULL
        """)
    Optional<StudentQuizAttempt> findOpenAttemptByProgressId(@Param("progressId") Long progressId);

    // Spring Data derived query — progressId navigates progress.id, isFinalTrue means isFinal = true
    boolean existsByProgressIdAndIsFinalTrue(Long progressId);

    @Query("""
        SELECT a FROM StudentQuizAttempt a
        WHERE a.submittedAt IS NULL
          AND a.expiresAt < :now
        """)
    List<StudentQuizAttempt> findExpiredOpenAttempts(@Param("now") OffsetDateTime now);

    // Returns long — JPQL COUNT always returns Long
    @Query("""
        SELECT COUNT(a) FROM StudentQuizAttempt a
        WHERE a.progress.id = :progressId
          AND a.submittedAt IS NOT NULL
        """)
    long countSubmittedByProgressId(@Param("progressId") Long progressId);

    @Query("""
        SELECT a FROM StudentQuizAttempt a
        JOIN FETCH a.progress p
        JOIN FETCH p.item i
        WHERE p.enrollment.id = :enrollmentId
        ORDER BY i.id ASC, a.startedAt ASC
        """)
    List<StudentQuizAttempt> findAllByEnrollmentId(@Param("enrollmentId") UUID enrollmentId);

    @Query("""
        SELECT a FROM StudentQuizAttempt a
        WHERE a.progress.id = :progressId
        ORDER BY a.startedAt ASC
        """)
    List<StudentQuizAttempt> findAllByProgressId(@Param("progressId") Long progressId);

    @Modifying
    @Query("DELETE FROM StudentQuizAttempt a WHERE a.progress.id = :progressId")
    void deleteAllByProgressId(@Param("progressId") Long progressId);

    @Modifying
    @Query("""
        DELETE FROM StudentQuizAttempt a
        WHERE a.progress.id IN (
            SELECT p.id FROM StudentProgress p WHERE p.enrollment.id = :enrollmentId
        )
        """)
    void deleteAllByEnrollmentId(@Param("enrollmentId") UUID enrollmentId);
}
