package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> {

    Optional<MediaAsset> findByIdAndCourseIdAndIsDeletedFalse(Long id, UUID courseId);

    Optional<MediaAsset> findByIdAndIsDeletedFalse(Long id);

    List<MediaAsset> findByCourseIdAndIsDeletedFalseOrderByCreatedAtDesc(UUID courseId);
}
