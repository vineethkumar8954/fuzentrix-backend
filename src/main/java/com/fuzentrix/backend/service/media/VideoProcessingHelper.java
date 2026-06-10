package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.TranscodeException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoProcessingHelper {

    private final MediaAssetRepository mediaAssetRepository;
    private final VideoContentRepository videoContentRepository;

    /**
     * Bumps @Version to acquire an optimistic lock on the record.
     * If two scheduler nodes both pick the same asset, one will throw OptimisticLockException here.
     */
    @Transactional
    public void lockRecord(Long mediaId) {
        MediaAsset asset = mediaAssetRepository.findById(mediaId)
                .orElseThrow(() -> new TranscodeException("Asset not found: " + mediaId));
        asset.setTranscodeStartedAt(OffsetDateTime.now());
        mediaAssetRepository.save(asset);
        log.info("[VideoProcessingHelper] Asset locked for processing — mediaId={} publicId={}", mediaId, asset.getPublicId());
    }

    /**
     * Marks the asset READY, writes duration, and backfills s3Key on all linked VideoContent rows.
     * Must run in its own transaction so the @Modifying bulk update is applied correctly.
     */
    @Transactional
    public void markReady(Long mediaId, MediaAsset asset, String manifestKey, Integer durationSeconds) {
        asset.setUploadStatus(UploadStatus.READY);
        asset.setManifestKey(manifestKey);
        asset.setDurationSeconds(durationSeconds);
        asset.setTranscodeEndedAt(OffsetDateTime.now());
        mediaAssetRepository.save(asset);
        videoContentRepository.updateS3KeyByMediaAssetId(mediaId, manifestKey);
        videoContentRepository.updateDurationByMediaAssetId(mediaId, durationSeconds);
        log.info("Asset marked READY. mediaId={} manifestKey={} durationSeconds={}", mediaId, manifestKey, durationSeconds);
    }

    /**
     * Marks the asset FAILED. Truncates reason to 500 chars to avoid column overflow.
     */
    @Transactional
    public void markFailed(Long mediaId, String reason) {
        mediaAssetRepository.findById(mediaId).ifPresent(asset -> {
            asset.setUploadStatus(UploadStatus.FAILED);
            asset.setFailureReason(reason != null && reason.length() > 500
                ? reason.substring(0, 500) : reason);
            asset.setTranscodeEndedAt(OffsetDateTime.now());
            mediaAssetRepository.save(asset);
            log.warn("Asset marked FAILED. mediaId={} reason={}", mediaId, reason);
        });
    }
}
