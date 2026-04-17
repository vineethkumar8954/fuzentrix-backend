package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.VideoContent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VideoContentRepository extends JpaRepository<VideoContent, Long> {
    Optional<VideoContent> findByItemId(Long itemId);
}
