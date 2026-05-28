package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.StudentProgress;
import com.fuzentrix.backend.enums.ProgressStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentProgressRepository extends JpaRepository<StudentProgress, Long> {

    Optional<StudentProgress> findByEnrollmentIdAndItemId(UUID enrollmentId, Long itemId);

    List<StudentProgress> findByEnrollmentId(UUID enrollmentId);

    @Query("""
        SELECT sp FROM StudentProgress sp
        WHERE sp.enrollment.id = :enrollmentId
        """)
    List<StudentProgress> findAllByEnrollmentId(@Param("enrollmentId") UUID enrollmentId);

    // Returns long — JPQL COUNT always returns Long
    @Query("""
        SELECT COUNT(sp) FROM StudentProgress sp
        WHERE sp.enrollment.id = :enrollmentId
          AND sp.status = :completed
        """)
    long countCompletedByEnrollmentId(
            @Param("enrollmentId") UUID enrollmentId,
            @Param("completed") ProgressStatus completed);

    @Modifying
    @Query("DELETE FROM StudentProgress sp WHERE sp.enrollment.id = :enrollmentId AND sp.item.id = :itemId")
    void deleteByEnrollmentIdAndItemId(
            @Param("enrollmentId") UUID enrollmentId,
            @Param("itemId") Long itemId);

    @Modifying
    @Query("DELETE FROM StudentProgress sp WHERE sp.enrollment.id = :enrollmentId")
    void deleteAllByEnrollmentId(@Param("enrollmentId") UUID enrollmentId);

    @Query("SELECT COUNT(sp) > 0 FROM StudentProgress sp WHERE sp.item.id = :itemId AND sp.status = :status")
    boolean existsCompletedByItemId(@Param("itemId") Long itemId, @Param("status") ProgressStatus status);

    @Modifying
    @Query("DELETE FROM StudentProgress sp WHERE sp.item.id = :itemId")
    void deleteAllByItemId(@Param("itemId") Long itemId);
}
