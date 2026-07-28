package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.CodePlayground;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CodePlaygroundRepository extends JpaRepository<CodePlayground, Long> {
    List<CodePlayground> findByUserIdOrderByUpdatedAtDesc(UUID userId);
    Optional<CodePlayground> findByIdAndUserId(Long id, UUID userId);
}
