package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> {

    // Legacy Long-ID queries kept for internal use (e.g. VideoProcessingService)
    Optional<MediaAsset> findByIdAndCourseIdAndIsDeletedFalse(Long id, UUID courseId);
    Optional<MediaAsset> findByIdAndIsDeletedFalse(Long id);

    // Public-UUID queries — used by all frontend-facing endpoints
    Optional<MediaAsset> findByPublicIdAndIsDeletedFalse(UUID publicId);
    Optional<MediaAsset> findByPublicIdAndCourseIdAndIsDeletedFalse(UUID publicId, UUID courseId);

    List<MediaAsset> findByCourseIdAndIsDeletedFalseOrderByCreatedAtDesc(UUID courseId);

    List<MediaAsset> findByCourseIdInAndUploadStatusAndIsDeletedFalse(Collection<UUID> courseIds, UploadStatus uploadStatus);

    boolean existsByUploadedByAndIsDeletedFalse(UUID uploadedBy);

    // Used by TranscodeScheduler
    boolean existsByUploadStatusAndIsDeletedFalse(UploadStatus uploadStatus);
    Optional<MediaAsset> findFirstByUploadStatusAndIsDeletedFalseOrderByCreatedAtAsc(UploadStatus uploadStatus);

    // Resets assets stuck in PROCESSING (crashed/never-started) back to UPLOADED.
    // Uses @Modifying query to bypass @Version check — safe here because stuck assets
    // have no concurrent writer by definition.
    @Modifying
    @Query("""
        UPDATE MediaAsset m
        SET m.uploadStatus = :uploaded, m.transcodeStartedAt = null
        WHERE m.uploadStatus = :processing
        AND m.isDeleted = false
        AND (m.transcodeStartedAt IS NULL OR m.transcodeStartedAt < :cutoff)
        """)
    int resetStuckProcessingAssets(
        @Param("processing") UploadStatus processing,
        @Param("uploaded")   UploadStatus uploaded,
        @Param("cutoff")     OffsetDateTime cutoff);
}
