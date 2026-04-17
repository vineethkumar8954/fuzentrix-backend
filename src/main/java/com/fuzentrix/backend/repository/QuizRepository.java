package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.Quiz;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QuizRepository extends JpaRepository<Quiz, Long> {
    Optional<Quiz> findByItemId(Long itemId);
}
