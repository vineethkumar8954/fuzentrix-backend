package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.StudentAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StudentAnswerRepository extends JpaRepository<StudentAnswer, Long> {

    // Underscore notation navigates @ManyToOne association: attempt.id
    List<StudentAnswer> findByAttempt_Id(Long attemptId);

    // Fetch answers with question and options in one query to avoid N+1 on result building
    @Query("""
        SELECT sa FROM StudentAnswer sa
        JOIN FETCH sa.question q
        LEFT JOIN FETCH q.options
        WHERE sa.attempt.id = :attemptId
        """)
    List<StudentAnswer> findByAttemptIdWithQuestion(@Param("attemptId") Long attemptId);
}
