package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.VideoContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface VideoContentRepository extends JpaRepository<VideoContent, Long> {

    Optional<VideoContent> findByItemId(Long itemId);

    /**
     * Backfills the HLS manifest key on every VideoContent row that references the given
     * MediaAsset. Called by VideoProcessingHelper.markReady() after transcoding completes.
     * One asset can be linked to multiple VideoContent rows (same video reused across courses).
     */
    boolean existsByMediaAssetIdAndItemIsDeletedFalse(Long mediaAssetId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE VideoContent v SET v.s3Key = :key WHERE v.mediaAssetId = :mediaAssetId")
    void updateS3KeyByMediaAssetId(@Param("mediaAssetId") Long mediaAssetId, @Param("key") String key);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE VideoContent v SET v.durationSeconds = :durationSeconds WHERE v.mediaAssetId = :mediaAssetId")
    void updateDurationByMediaAssetId(@Param("mediaAssetId") Long mediaAssetId, @Param("durationSeconds") Integer durationSeconds);
}
