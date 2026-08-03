package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, Long> {

    // IDOR prevention — validates question belongs to quiz, which belongs to item
    Optional<QuizQuestion> findByIdAndQuizItemId(Long id, Long itemId);

    List<QuizQuestion> findByQuizIdOrderBySortOrderAsc(Long quizId);

    // JOIN FETCH prevents N+1 when options are accessed on each question (e.g. reorderQuestions response mapping)
    @Query("SELECT q FROM QuizQuestion q LEFT JOIN FETCH q.options o WHERE q.quiz.id = :quizId ORDER BY q.sortOrder ASC, o.id ASC")
    List<QuizQuestion> findByQuizIdWithOptions(@Param("quizId") Long quizId);

    @Query("SELECT COALESCE(MAX(qq.sortOrder), 0) FROM QuizQuestion qq WHERE qq.quiz.id = :quizId")
    int findMaxSortOrderByQuizId(@Param("quizId") Long quizId);

    @Query("SELECT q.quiz.item.id FROM QuizQuestion q WHERE q.quiz.item.id IN :itemIds GROUP BY q.quiz.item.id")
    List<Long> findItemIdsWithQuestions(@Param("itemIds") Collection<Long> itemIds);
}
