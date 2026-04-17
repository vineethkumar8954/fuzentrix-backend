package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, Long> {

    // IDOR prevention — validates question belongs to quiz, which belongs to item
    Optional<QuizQuestion> findByIdAndQuizItemId(Long id, Long itemId);

    List<QuizQuestion> findByQuizIdOrderBySortOrderAsc(Long quizId);

    @Query("SELECT COALESCE(MAX(qq.sortOrder), 0) FROM QuizQuestion qq WHERE qq.quiz.id = :quizId")
    int findMaxSortOrderByQuizId(@Param("quizId") Long quizId);
}
