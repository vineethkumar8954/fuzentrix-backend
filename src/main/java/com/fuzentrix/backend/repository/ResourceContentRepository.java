package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.ResourceContent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ResourceContentRepository extends JpaRepository<ResourceContent, Long> {
    Optional<ResourceContent> findByItemId(Long itemId);
}
