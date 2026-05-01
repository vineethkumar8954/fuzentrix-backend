package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.CodingTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CodingTaskRepository extends JpaRepository<CodingTask, Long> {
    Optional<CodingTask> findByItemId(Long itemId);
}
